use crate::adb::TokenRegistry;
use crate::input::{self, HeldMouseButtons};
use crate::media::{self, ClientCommand};
use crate::wifi;
use axum::extract::ws::{Message, WebSocket, WebSocketUpgrade};
use axum::extract::{ConnectInfo, Request, State};
use axum::http::{header, HeaderMap, StatusCode};
use axum::middleware::{self, Next};
use axum::response::IntoResponse;
use axum::routing::get;
use axum::{Json, Router};
use serde::Serialize;
use std::net::SocketAddr;
use std::sync::Arc;
use tokio::sync::{broadcast, watch, Notify};
use tracing::{debug, info, warn};

#[derive(Clone)]
pub struct AppState {
    pub tx: broadcast::Sender<Arc<String>>,
    pub latest: watch::Receiver<Option<Arc<String>>>,
    pub refresh_now: Arc<Notify>,
    pub tokens: TokenRegistry,
    pub require_auth: bool,
}

#[derive(Serialize)]
struct HealthResponse {
    status: &'static str,
    version: &'static str,
    auth_required: bool,
}

pub fn build_router(state: AppState) -> Router {
    let ws_route = Router::new()
        .route("/ws", get(ws_handler))
        .route_layer(middleware::from_fn_with_state(state.clone(), require_usb_token));

    Router::new()
        .route("/health", get(health_handler))
        .merge(ws_route)
        .with_state(state)
}

async fn require_usb_token(
    State(state): State<AppState>,
    req: Request,
    next: Next,
) -> impl IntoResponse {
    // Reject non-private/public IPs even if router port forwarding is ever misconfigured
    if let Some(ConnectInfo(addr)) = req.extensions().get::<ConnectInfo<SocketAddr>>() {
        if !wifi::is_private_ip(addr.ip()) {
            return (StatusCode::FORBIDDEN, "only local network connections allowed").into_response();
        }
    }
    if state.require_auth {
        let authorized = extract_bearer(req.headers())
            .map(|token| state.tokens.is_valid(token))
            .unwrap_or(false);
        if !authorized {
            return (StatusCode::UNAUTHORIZED, "invalid or missing auth token").into_response();
        }
    }
    next.run(req).await.into_response()
}

async fn health_handler(State(state): State<AppState>) -> Json<HealthResponse> {
    Json(HealthResponse {
        status: "ok",
        version: env!("CARGO_PKG_VERSION"),
        auth_required: state.require_auth,
    })
}

async fn ws_handler(
    ws: WebSocketUpgrade,
    State(state): State<AppState>,
) -> impl IntoResponse {
    ws.on_upgrade(move |socket| handle_socket(socket, state))
}

fn extract_bearer(headers: &HeaderMap) -> Option<&str> {
    let val = headers.get(header::AUTHORIZATION)?.to_str().ok()?;
    val.strip_prefix("Bearer ").map(str::trim)
}

async fn handle_socket(mut socket: WebSocket, state: AppState) {
    info!("phone connected to metrics stream");
    let mut rx = state.tx.subscribe();
    // Wake the metrics collector immediately from idle sleep
    state.refresh_now.notify_one();

    // Send the most recent snapshot right away so the phone UI renders immediately.
    let initial = state.latest.borrow().clone();
    if let Some(payload) = initial {
        if socket.send(Message::Text((*payload).clone().into())).await.is_err() {
            return;
        }
    }

    let mut held_buttons = HeldMouseButtons::default();
    let mut logged_first_trackpad = false;
    let mut logged_trackpad_err = false;

    loop {
        tokio::select! {
            recv = rx.recv() => {
                match recv {
                    Ok(payload) => {
                        if socket.send(Message::Text((*payload).clone().into())).await.is_err() {
                            break;
                        }
                    }
                    Err(broadcast::error::RecvError::Lagged(n)) => {
                        debug!(skipped = n, "client lagged behind metrics stream");
                    }
                    Err(broadcast::error::RecvError::Closed) => break,
                }
            }
            incoming = socket.recv() => {
                match incoming {
                    Some(Ok(Message::Text(text))) => {
                        match serde_json::from_str::<ClientCommand>(text.as_str()) {
                            Ok(cmd) if cmd.is_pointer_event() => {
                                if !logged_first_trackpad {
                                    logged_first_trackpad = true;
                                    info!(cmd = ?cmd, "first trackpad event received from phone");
                                }
                                if let ClientCommand::MouseButton { ref button, down } = cmd {
                                    held_buttons.track(button, down);
                                }
                                match input::execute_mouse(&cmd) {
                                    Ok(()) => logged_trackpad_err = false,
                                    Err(e) => {
                                        if !logged_trackpad_err {
                                            logged_trackpad_err = true;
                                            warn!(error = %e, "failed to execute trackpad event (suppressing repeats until recovered)");
                                        }
                                    }
                                }
                            }
                            Ok(cmd) => {
                                let refresh = state.refresh_now.clone();
                                tokio::task::spawn_blocking(move || {
                                    if let Err(e) = media::execute_command(&cmd) {
                                        warn!(error = %e, "failed to execute phone command");
                                    } else {
                                        refresh.notify_one();
                                    }
                                });
                            }
                            Err(e) => warn!(error = %e, raw = %text, "ignored malformed client message"),
                        }
                    }
                    Some(Ok(Message::Ping(data))) => {
                        let _ = socket.send(Message::Pong(data)).await;
                    }
                    Some(Ok(Message::Close(_))) | None => break,
                    Some(Err(_)) => break,
                    _ => {}
                }
            }
        }
    }

    held_buttons.release_all();
    info!("phone disconnected from metrics stream");
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::body::Body;
    use axum::http::Request;
    use tower::ServiceExt;

    fn test_state(require_auth: bool) -> AppState {
        let (tx, _) = broadcast::channel(8);
        let (_, latest) = watch::channel(None);
        AppState {
            tx,
            latest,
            refresh_now: Arc::new(Notify::new()),
            tokens: TokenRegistry::default(),
            require_auth,
        }
    }

    #[tokio::test]
    async fn health_endpoint_responds_ok() {
        let app = build_router(test_state(true));
        let res = app
            .oneshot(Request::builder().uri("/health").body(Body::empty()).unwrap())
            .await
            .unwrap();
        assert_eq!(res.status(), StatusCode::OK);
    }

    #[tokio::test]
    async fn ws_rejects_missing_token_when_auth_enabled() {
        let app = build_router(test_state(true));
        let res = app
            .oneshot(Request::builder().uri("/ws").body(Body::empty()).unwrap())
            .await
            .unwrap();
        assert_eq!(res.status(), StatusCode::UNAUTHORIZED);
    }
}
