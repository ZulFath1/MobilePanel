#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod adb;
mod config;
mod media;
mod metrics;
mod server;
mod tray;

use adb::TokenRegistry;
use config::Config;
use metrics::MetricsCollector;
use server::{build_router, AppState};
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::sync::Arc;
use std::time::Duration;
use tokio::net::TcpListener;
use tokio::sync::{broadcast, watch, Notify};
use tracing::{error, info, warn};
use tracing_subscriber::EnvFilter;

fn init_logging() {
    let filter = EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info"));

    // In release Windows GUI builds (no console window), write logs next to the executable on D:
    #[cfg(all(windows, not(debug_assertions)))]
    {
        if let Ok(exe) = std::env::current_exe() {
            if let Some(dir) = exe.parent() {
                let log_path = dir.join("rustpanel-agent.log");
                if let Ok(file) = std::fs::File::create(log_path) {
                    tracing_subscriber::fmt()
                        .with_env_filter(filter)
                        .with_target(false)
                        .with_ansi(false)
                        .compact()
                        .with_writer(std::sync::Mutex::new(file))
                        .init();
                    return;
                }
            }
        }
    }

    tracing_subscriber::fmt()
        .with_env_filter(filter)
        .with_target(false)
        .compact()
        .init();
}

#[tokio::main]
async fn main() {
    init_logging();

    let cfg = match Config::from_env() {
        Ok(c) => c,
        Err(msg) => {
            println!("{msg}");
            return;
        }
    };

    if let Some(enable) = cfg.set_autostart {
        if let Err(e) = tray::set_autostart(enable) {
            error!(error = %e, "failed to update Start with Windows setting");
            std::process::exit(1);
        }
        return;
    }

    // Prevent launching duplicate agent instances
    let _single_instance = match tray::acquire_single_instance() {
        Some(guard) => guard,
        None => {
            info!("RustPanel agent is already running; exiting duplicate instance");
            return;
        }
    };

    let (shutdown_tx, shutdown_rx) = watch::channel(false);
    let (metrics_tx, _) = broadcast::channel::<Arc<String>>(16);
    let (latest_tx, latest_rx) = watch::channel::<Option<Arc<String>>>(None);
    let refresh_now = Arc::new(Notify::new());
    let tokens = TokenRegistry::default();

    // Background task: collect PC metrics on interval (or immediately after a volume/media command)
    let collector_tx = metrics_tx.clone();
    let collector_shutdown = shutdown_rx.clone();
    let collector_refresh = refresh_now.clone();
    let interval_ms = cfg.interval_ms;
    let collector_handle = tokio::spawn(async move {
        let mut collector = MetricsCollector::new().await;
        // Brief initial delay (>= sysinfo::MINIMUM_CPU_UPDATE_INTERVAL) so first CPU delta is accurate
        tokio::time::sleep(Duration::from_millis(250)).await;
        let mut ticker = tokio::time::interval(Duration::from_millis(interval_ms));
        ticker.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);

        let mut shutdown = collector_shutdown;
        loop {
            tokio::select! {
                _ = ticker.tick() => {
                    let snapshot = collector.collect().await;
                    if let Ok(json) = serde_json::to_string(&snapshot) {
                        let arc = Arc::new(json);
                        let _ = latest_tx.send(Some(arc.clone()));
                        let _ = collector_tx.send(arc);
                    }
                }
                _ = collector_refresh.notified() => {
                    // Brief pause for Windows GSMTC/audio state to reflect the command
                    tokio::time::sleep(Duration::from_millis(45)).await;
                    let snapshot = collector.collect().await;
                    if let Ok(json) = serde_json::to_string(&snapshot) {
                        let arc = Arc::new(json);
                        let _ = latest_tx.send(Some(arc.clone()));
                        let _ = collector_tx.send(arc);
                    }
                }
                _ = shutdown.changed() => {
                    if *shutdown.borrow() {
                        break;
                    }
                }
            }
        }
    });

    // Background task: manage USB adb reverse & sync app token
    let adb_handle = tokio::spawn(adb::run_adb_watcher(
        cfg.port,
        cfg.adb_path.clone(),
        tokens.clone(),
        shutdown_rx.clone(),
    ));

    // Strictly bind to loopback 127.0.0.1 only (never exposed to Wi-Fi/LAN)
    let addr = SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), cfg.port);
    let listener = match TcpListener::bind(addr).await {
        Ok(l) => l,
        Err(e) => {
            error!(%addr, error = %e, "failed to bind loopback port");
            std::process::exit(1);
        }
    };

    if cfg.no_auth {
        warn!("running with --no-auth (local testing mode; do not use daily)");
    }

    info!(
        addr = %addr,
        interval_ms = cfg.interval_ms,
        auth = !cfg.no_auth,
        autostart = tray::is_autostart_enabled(),
        "RustPanel agent listening on loopback (USB ADB only)"
    );

    // Windows System Tray icon (right-click -> Start with Windows / Exit)
    let tray_handle = if cfg.no_tray {
        None
    } else {
        Some(tray::spawn_tray(cfg.port, shutdown_tx.clone()))
    };

    let state = AppState {
        tx: metrics_tx,
        latest: latest_rx,
        refresh_now,
        tokens,
        require_auth: !cfg.no_auth,
    };

    let router = build_router(state);

    let mut server_shutdown_rx = shutdown_rx.clone();
    let ctrl_c_tx = shutdown_tx.clone();
    let serve_result = axum::serve(listener, router)
        .with_graceful_shutdown(async move {
            tokio::select! {
                _ = tokio::signal::ctrl_c() => {
                    info!("Ctrl+C received; shutting down RustPanel agent...");
                    let _ = ctrl_c_tx.send(true);
                }
                _ = async {
                    while !*server_shutdown_rx.borrow() {
                        if server_shutdown_rx.changed().await.is_err() {
                            break;
                        }
                    }
                } => {
                    info!("shutdown requested from system tray...");
                }
            }
        })
        .await;

    if let Err(e) = serve_result {
        error!(error = %e, "server error");
    }

    let _ = shutdown_tx.send(true);
    let _ = tokio::join!(collector_handle, adb_handle);
    if let Some(tray) = tray_handle {
        tray.stop();
    }
    info!("RustPanel agent stopped");
}
