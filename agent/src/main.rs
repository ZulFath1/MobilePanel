#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod adb;
mod config;
mod deck;
mod input;
mod lyrics;
mod media;
mod metrics;
mod server;
mod tray;
mod wifi;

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

    // Local Wi-Fi pairing code (private LAN only, disabled if --usb-only)
    let wifi_code = if cfg.usb_only {
        None
    } else {
        let code = wifi::load_or_create_pair_code();
        tokens.set_wifi_code(code.clone());
        Some(code)
    };

    // Background task: collect PC metrics ONLY when at least one phone is connected (zero idle CPU/RAM)
    let collector_tx = metrics_tx.clone();
    let collector_shutdown = shutdown_rx.clone();
    let collector_refresh = refresh_now.clone();
    let interval_ms = cfg.interval_ms;
    let collector_handle = tokio::spawn(async move {
        let mut collector = MetricsCollector::new().await;
        let mut ticker = tokio::time::interval(Duration::from_millis(interval_ms));
        ticker.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);

        let mut shutdown = collector_shutdown;
        loop {
            // Sleep completely with 0% CPU when no phone is connected
            if collector_tx.receiver_count() == 0 {
                let timer_active = deck::poll_power_timer().is_some();
                if timer_active {
                    tokio::select! {
                        _ = tokio::time::sleep(Duration::from_secs(2)) => {}
                        _ = collector_refresh.notified() => {
                            tokio::time::sleep(Duration::from_millis(120)).await;
                        }
                        _ = shutdown.changed() => {
                            if *shutdown.borrow() {
                                break;
                            }
                        }
                    }
                    continue;
                }
                tokio::select! {
                    _ = collector_refresh.notified() => {
                        // Brief pause for fresh CPU delta on wake
                        tokio::time::sleep(Duration::from_millis(120)).await;
                        if collector_tx.receiver_count() > 0 {
                            let snapshot = collector.collect().await;
                            if let Ok(json) = serde_json::to_string(&snapshot) {
                                let arc = Arc::new(json);
                                let _ = latest_tx.send(Some(arc.clone()));
                                let _ = collector_tx.send(arc);
                            }
                        }
                    }
                    _ = shutdown.changed() => {
                        if *shutdown.borrow() {
                            break;
                        }
                    }
                }
                continue;
            }

            tokio::select! {
                _ = ticker.tick() => {
                    if collector_tx.receiver_count() == 0 {
                        continue;
                    }
                    let snapshot = collector.collect().await;
                    if let Ok(json) = serde_json::to_string(&snapshot) {
                        let arc = Arc::new(json);
                        let _ = latest_tx.send(Some(arc.clone()));
                        let _ = collector_tx.send(arc);
                    }
                }
                _ = collector_refresh.notified() => {
                    if collector_tx.receiver_count() == 0 {
                        continue;
                    }
                    // Brief pause for Windows GSMTC/audio state to reflect command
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

    // Bind to 0.0.0.0 (filtered strictly to private LAN IPs + Bearer token in middleware) or 127.0.0.1 (--usb-only)
    let bind_ip = if cfg.usb_only {
        IpAddr::V4(Ipv4Addr::LOCALHOST)
    } else {
        IpAddr::V4(Ipv4Addr::UNSPECIFIED)
    };
    let addr = SocketAddr::new(bind_ip, cfg.port);
    let listener = match TcpListener::bind(addr).await {
        Ok(l) => l,
        Err(e) => {
            error!(%addr, error = %e, "failed to bind server port");
            std::process::exit(1);
        }
    };

    if cfg.no_auth {
        warn!("running with --no-auth (local testing mode; do not use daily)");
    }

    let lan_ip = wifi::detect_local_ipv4().unwrap_or_else(|| "127.0.0.1".to_string());
    info!(
        addr = %addr,
        lan_ip = %lan_ip,
        port = cfg.port,
        wifi = wifi_code.is_some(),
        auth = !cfg.no_auth,
        autostart = tray::is_autostart_enabled(),
        "RustPanel agent listening (USB ADB + private LAN Wi-Fi)"
    );

    let tray_handle = if cfg.no_tray {
        None
    } else {
        Some(tray::spawn_tray(cfg.port, wifi_code, shutdown_tx.clone()))
    };

    let state = AppState {
        tx: metrics_tx,
        latest: latest_rx,
        refresh_now,
        tokens,
        require_auth: !cfg.no_auth,
    };

    let router = build_router(state).into_make_service_with_connect_info::<SocketAddr>();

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
