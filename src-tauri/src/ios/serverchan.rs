//! ServerChan (Max / SC3 / Turbo) offline push client for Android phones.
//!
//! Automatically detects the endpoint from the SendKey prefix:
//! - `scx-<uid>-<token>` (ServerChan Max) -> `POST https://<uid>.max.ft07.com/v1/send` with `Authorization: Bearer <key>`
//! - `sctp<uid>t<token>` (ServerChan3) -> `POST https://<uid>.push.ft07.com/send/<key>.send`
//! - `SCT...` (ServerChan Turbo) -> `POST https://sctapi.ftqq.com/<key>.send`
//!
//! The SendKey is never logged or included in errors.

use std::time::{Duration, Instant};

use async_trait::async_trait;
use serde::Serialize;

use super::wire::PushPlain;
use crate::i18n::Lang;

/// Payload posted to the ServerChan HTTP API.
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct ServerChanMessage {
    pub title: String,
    pub desp: String,
    #[serde(skip_serializing_if = "String::is_empty")]
    pub short: String,
    #[serde(skip_serializing_if = "String::is_empty")]
    pub tags: String,
}

impl ServerChanMessage {
    /// Builds a concise, notification-friendly alert from a `PushPlain` payload.
    pub fn from_push_plain(plain: &PushPlain) -> Self {
        let kind_label = match plain.k.as_str() {
            "confirm" => "Confirm",
            "follow.done" => "Done",
            "follow.waiting" => "Waiting",
            "follow.failed" => "Failed",
            "follow.incomplete" => "Incomplete",
            "note" => "Note",
            _ => "Ask",
        };
        let mut header_parts: Vec<&str> = Vec::new();
        let agent = plain.agent.trim();
        let project = plain.project.trim();
        let mac = plain.mac.trim();
        if !agent.is_empty() {
            header_parts.push(agent);
        }
        if !project.is_empty() && !project.eq_ignore_ascii_case(agent) {
            header_parts.push(project);
        }
        if header_parts.is_empty() && !mac.is_empty() {
            header_parts.push(mac);
        }
        let raw_title = if header_parts.is_empty() {
            format!("AskHuman ({kind_label})")
        } else {
            format!("AskHuman · {}", header_parts.join(" · "))
        };
        let title = sanitize_single_line(&raw_title, 128);
        let short = sanitize_single_line(&plain.text, 100);

        let mut lines: Vec<String> = Vec::new();
        let mut meta: Vec<&str> = Vec::new();
        if !mac.is_empty() {
            meta.push(mac);
        }
        if !agent.is_empty() {
            meta.push(agent);
        }
        if !project.is_empty() {
            meta.push(project);
        }
        if !meta.is_empty() {
            lines.push(format!("**{}**", meta.join(" · ")));
        }
        if let Some(session) = plain
            .session
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
        {
            lines.push(format!("> {session}"));
        }
        if !plain.text.trim().is_empty() {
            lines.push(plain.text.trim().to_string());
        }
        let desp = if lines.is_empty() {
            title.clone()
        } else {
            lines.join("\n\n")
        };

        Self {
            title,
            desp,
            short,
            tags: format!("AskHuman|{kind_label}"),
        }
    }

    pub fn test_alert(mac_name: &str, lang: Lang) -> Self {
        let host = mac_name.trim();
        let (title, body, short) = match lang {
            Lang::Zh => (
                if host.is_empty() {
                    "AskHuman 测试推送".to_string()
                } else {
                    format!("AskHuman 测试推送 · {host}")
                },
                "如果你在手机锁屏或通知栏看到这条消息，说明 Server酱 离线推送已经接通。"
                    .to_string(),
                "Server酱 离线推送测试成功".to_string(),
            ),
            Lang::En => (
                if host.is_empty() {
                    "AskHuman test push".to_string()
                } else {
                    format!("AskHuman test push · {host}")
                },
                "If you see this notification on your phone, ServerChan offline push is working."
                    .to_string(),
                "ServerChan offline push test succeeded".to_string(),
            ),
        };
        Self {
            title: sanitize_single_line(&title, 128),
            desp: body,
            short,
            tags: "AskHuman|Test".to_string(),
        }
    }
}

fn sanitize_single_line(raw: &str, max_chars: usize) -> String {
    let cleaned: String = raw
        .chars()
        .map(|c| {
            if c == '\n' || c == '\r' || c == '\t' {
                ' '
            } else {
                c
            }
        })
        .collect();
    let trimmed = cleaned.split_whitespace().collect::<Vec<_>>().join(" ");
    let mut out = String::new();
    for (idx, ch) in trimmed.chars().enumerate() {
        if idx >= max_chars {
            out.push('…');
            break;
        }
        out.push(ch);
    }
    out
}

/// Resolved ServerChan target URL and optional Bearer token (used by ServerChan Max `/v1/send`).
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ServerChanEndpoint {
    pub url: String,
    pub bearer_token: Option<String>,
}

/// Resolves a ServerChan SendKey to its HTTPS send endpoint and auth mode.
///
/// - `scx-<uid>-<token>` (ServerChan Max) -> `https://<uid>.max.ft07.com/v1/send` + `Bearer <key>`
/// - `sctp<uid>t<token>` (ServerChan3) -> `https://<uid>.push.ft07.com/send/<key>.send`
/// - `SCT<token>` (ServerChan Turbo) -> `https://sctapi.ftqq.com/<key>.send`
pub fn parse_endpoint(sendkey: &str) -> Result<ServerChanEndpoint, String> {
    let key = sendkey.trim();
    if key.is_empty() {
        return Err("ServerChan SendKey is empty".to_string());
    }
    if key.len() > 256
        || !key
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'_' || b == b'-')
    {
        return Err("ServerChan SendKey contains invalid characters".to_string());
    }
    let lower = key.to_ascii_lowercase();
    if let Some(rest) = lower.strip_prefix("scx-") {
        if let Some((uid, token)) = rest.split_once('-') {
            if !uid.is_empty() && uid.bytes().all(|b| b.is_ascii_digit()) && !token.is_empty() {
                return Ok(ServerChanEndpoint {
                    url: format!("https://{uid}.max.ft07.com/v1/send"),
                    bearer_token: Some(key.to_string()),
                });
            }
        }
        return Err("ServerChan Max SendKey must match scx-<uid>-<token>".to_string());
    }
    if let Some(rest) = lower.strip_prefix("sctp") {
        let digits_len = rest.bytes().take_while(|b| b.is_ascii_digit()).count();
        if digits_len > 0 && rest.as_bytes().get(digits_len) == Some(&b't') {
            let uid = &rest[..digits_len];
            return Ok(ServerChanEndpoint {
                url: format!("https://{uid}.push.ft07.com/send/{key}.send"),
                bearer_token: None,
            });
        }
        return Err("ServerChan3 SendKey must start with sctp<uid>t...".to_string());
    }
    Ok(ServerChanEndpoint {
        url: format!("https://sctapi.ftqq.com/{key}.send"),
        bearer_token: None,
    })
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ServerChanOutcome {
    Accepted,
    Failed(String),
}

// clippy 1.99 reports `double_must_use` on the methods `async_trait` generates.
#[allow(clippy::double_must_use)]
#[async_trait]
pub trait ServerChanClient: Send + Sync {
    async fn send(&self, sendkey: &str, message: &ServerChanMessage) -> ServerChanOutcome;
}

pub struct HttpServerChanClient {
    http: reqwest::Client,
    /// Optional override base URL used strictly in unit tests (`http://127.0.0.1:...`).
    #[cfg(test)]
    base_url_override: Option<String>,
}

impl HttpServerChanClient {
    pub fn new() -> Self {
        let http = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(3))
            .timeout(Duration::from_millis(6500))
            .build()
            .unwrap_or_default();
        Self {
            http,
            #[cfg(test)]
            base_url_override: None,
        }
    }

    #[cfg(test)]
    fn with_base_url(base_url: String) -> Self {
        let mut client = Self::new();
        client.base_url_override = Some(base_url);
        client
    }

    fn resolve_endpoint(&self, sendkey: &str) -> Result<ServerChanEndpoint, String> {
        #[cfg_attr(not(test), allow(unused_mut))]
        let mut parsed = parse_endpoint(sendkey)?;
        #[cfg(test)]
        if let Some(base) = &self.base_url_override {
            let suffix = parsed
                .url
                .find("/v1/")
                .or_else(|| parsed.url.find("/send/"))
                .map(|idx| &parsed.url[idx..])
                .or_else(|| parsed.url.rsplit_once('/').map(|(_, tail)| tail))
                .unwrap_or("/send");
            parsed.url = if suffix.starts_with('/') {
                format!("{}{}", base.trim_end_matches('/'), suffix)
            } else {
                format!("{}/{}", base.trim_end_matches('/'), suffix)
            };
        }
        Ok(parsed)
    }

    async fn attempt(
        &self,
        endpoint: &ServerChanEndpoint,
        message: &ServerChanMessage,
    ) -> Result<ServerChanOutcome, String> {
        let mut req = self.http.post(&endpoint.url).json(message);
        if let Some(token) = endpoint.bearer_token.as_deref() {
            req = req.bearer_auth(token);
        }
        let response = req.send().await.map_err(describe_error)?;
        let status = response.status().as_u16();
        let body = response.text().await.unwrap_or_default();
        if (500..=599).contains(&status) {
            return Err(format!("ServerChan returned HTTP {status}"));
        }
        let parsed_doc = serde_json::from_str::<serde_json::Value>(&body).ok();
        if !(200..=299).contains(&status) {
            let detail = parsed_doc.as_ref().and_then(|doc| {
                let code = doc
                    .get("code")
                    .and_then(|v| v.as_str())
                    .or_else(|| doc.get("error").and_then(|v| v.as_str()));
                let msg = doc.get("message").and_then(|v| v.as_str());
                match (code, msg) {
                    (Some(c), Some(m)) if !m.is_empty() => Some(format!("{c}: {m}")),
                    (Some(c), _) => Some(c.to_string()),
                    (_, Some(m)) if !m.is_empty() => Some(m.to_string()),
                    _ => None,
                }
            });
            return Ok(ServerChanOutcome::Failed(match detail {
                Some(detail) => format!("ServerChan HTTP {status} ({detail})"),
                None => format!("ServerChan returned HTTP {status}"),
            }));
        }
        if let Some(doc) = parsed_doc {
            if let Some(code) = doc.get("code").and_then(|v| v.as_i64()) {
                if code != 0 {
                    let msg = doc
                        .get("message")
                        .or_else(|| doc.get("info"))
                        .and_then(|v| v.as_str())
                        .unwrap_or("request rejected");
                    return Ok(ServerChanOutcome::Failed(format!(
                        "ServerChan error {code}: {msg}"
                    )));
                }
            }
        }
        Ok(ServerChanOutcome::Accepted)
    }
}

impl Default for HttpServerChanClient {
    fn default() -> Self {
        Self::new()
    }
}

/// Formats an error without its URL so the SendKey can never appear in logs or UI messages.
fn describe_error(error: reqwest::Error) -> String {
    if error.is_timeout() {
        return "ServerChan did not answer in time".to_string();
    }
    let error = error.without_url();
    error.to_string()
}

#[async_trait]
impl ServerChanClient for HttpServerChanClient {
    async fn send(&self, sendkey: &str, message: &ServerChanMessage) -> ServerChanOutcome {
        let endpoint = match self.resolve_endpoint(sendkey) {
            Ok(endpoint) => endpoint,
            Err(error) => return ServerChanOutcome::Failed(error),
        };
        match self.attempt(&endpoint, message).await {
            Ok(outcome) => outcome,
            Err(_) => {
                tokio::time::sleep(Duration::from_millis(400)).await;
                match self.attempt(&endpoint, message).await {
                    Ok(outcome) => outcome,
                    Err(error) => ServerChanOutcome::Failed(error),
                }
            }
        }
    }
}

/// Sends one live test push and returns the round-trip latency in milliseconds.
pub async fn send_test(sendkey: &str, mac_name: &str, lang: Lang) -> Result<u64, String> {
    let client = HttpServerChanClient::new();
    let msg = ServerChanMessage::test_alert(mac_name, lang);
    let started = Instant::now();
    match client.send(sendkey, &msg).await {
        ServerChanOutcome::Accepted => Ok(started.elapsed().as_millis() as u64),
        ServerChanOutcome::Failed(err) => Err(err),
    }
}

pub fn log_line(
    collapse_id: &str,
    phone_id: &str,
    outcome: &ServerChanOutcome,
    elapsed: Duration,
) -> String {
    let verdict = match outcome {
        ServerChanOutcome::Accepted => "ok".to_string(),
        ServerChanOutcome::Failed(reason) => format!("failed ({reason})"),
    };
    let short_phone: String = phone_id.chars().take(6).collect();
    format!(
        "push(serverchan) {} -> phone {}: {} ({} ms)",
        collapse_id,
        short_phone,
        verdict,
        elapsed.as_millis()
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_endpoint_supports_max_sc3_and_turbo_and_rejects_bad_keys() {
        assert_eq!(
            parse_endpoint("scx-42-AbCdEf0123456789GhIjKlMn").unwrap(),
            ServerChanEndpoint {
                url: "https://42.max.ft07.com/v1/send".to_string(),
                bearer_token: Some("scx-42-AbCdEf0123456789GhIjKlMn".to_string()),
            }
        );
        assert_eq!(
            parse_endpoint("sctp12345tAbCdEf99").unwrap(),
            ServerChanEndpoint {
                url: "https://12345.push.ft07.com/send/sctp12345tAbCdEf99.send".to_string(),
                bearer_token: None,
            }
        );
        assert_eq!(
            parse_endpoint("SCTP99tToken_1-2").unwrap(),
            ServerChanEndpoint {
                url: "https://99.push.ft07.com/send/SCTP99tToken_1-2.send".to_string(),
                bearer_token: None,
            }
        );
        assert_eq!(
            parse_endpoint("SCT12345TAbCdEf").unwrap(),
            ServerChanEndpoint {
                url: "https://sctapi.ftqq.com/SCT12345TAbCdEf.send".to_string(),
                bearer_token: None,
            }
        );
        assert!(parse_endpoint("").is_err());
        assert!(parse_endpoint("scx-bad-token").is_err());
        assert!(parse_endpoint("scx-42-").is_err());
        assert!(parse_endpoint("sctpbad").is_err());
        assert!(parse_endpoint("SCT123/../../evil").is_err());
        assert!(parse_endpoint("SCT123?foo=bar").is_err());
    }

    #[test]
    fn message_formats_title_short_and_markdown_body() {
        let plain = PushPlain {
            eid: None,
            k: "ask".into(),
            rid: Some("req-1".into()),
            mac: "MyMac".into(),
            agent: "Codex".into(),
            project: "SampleApp".into(),
            session: Some("Fix notifications".into()),
            text: "Line one\nLine two".into(),
            ts: 1_800_000_000_000,
        };
        let msg = ServerChanMessage::from_push_plain(&plain);
        assert_eq!(msg.title, "AskHuman · Codex · SampleApp");
        assert_eq!(msg.short, "Line one Line two");
        assert!(msg.desp.contains("**MyMac · Codex · SampleApp**"));
        assert!(msg.desp.contains("> Fix notifications"));
        assert_eq!(msg.tags, "AskHuman|Ask");
    }

    async fn serve_once(
        status: &'static str,
        body: &'static str,
    ) -> (String, tokio::task::JoinHandle<String>) {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let base = format!("http://{}", listener.local_addr().unwrap());
        let task = tokio::spawn(async move {
            let (mut stream, _) = listener.accept().await.unwrap();
            let mut buf = [0u8; 4096];
            let n = stream.read(&mut buf).await.unwrap();
            let req = String::from_utf8_lossy(&buf[..n]).to_string();
            let reply = format!(
                "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                body.len()
            );
            stream.write_all(reply.as_bytes()).await.unwrap();
            req
        });
        (base, task)
    }

    #[tokio::test]
    async fn http_client_handles_success_and_api_errors_without_leaking_key() {
        let key = "sctp42tSuperSecretKey";
        let msg = ServerChanMessage::test_alert("SampleMac", Lang::En);

        let (base, req_task) = serve_once("200 OK", r#"{"code":0,"message":"success"}"#).await;
        let client = HttpServerChanClient::with_base_url(base);
        assert_eq!(client.send(key, &msg).await, ServerChanOutcome::Accepted);
        let req = req_task.await.unwrap();
        assert!(req.starts_with("POST /send/sctp42tSuperSecretKey.send HTTP/1.1"));

        let (base_err, _) = serve_once("200 OK", r#"{"code":40001,"message":"invalid key"}"#).await;
        let client_err = HttpServerChanClient::with_base_url(base_err);
        let outcome = client_err.send(key, &msg).await;
        match outcome {
            ServerChanOutcome::Failed(reason) => {
                assert!(reason.contains("40001"), "{reason}");
                assert!(!reason.contains(key), "key leaked in error: {reason}");
            }
            other => panic!("expected Failed, got {other:?}"),
        }

        // ServerChan Max uses /v1/send with Authorization: Bearer <sendkey> and HTTP status codes.
        let max_key = "scx-77-MaxSecretToken1234567890AB";
        let (max_base, max_req_task) =
            serve_once("200 OK", r#"{"pushid":"401","message_id":"401"}"#).await;
        let max_client = HttpServerChanClient::with_base_url(max_base);
        assert_eq!(
            max_client.send(max_key, &msg).await,
            ServerChanOutcome::Accepted
        );
        let max_req = max_req_task.await.unwrap();
        assert!(max_req.starts_with("POST /v1/send HTTP/1.1"), "{max_req}");
        assert!(
            max_req.to_ascii_lowercase().contains(&format!(
                "authorization: bearer {}",
                max_key.to_ascii_lowercase()
            )),
            "{max_req}"
        );

        let (max_401_base, _) = serve_once(
            "401 Unauthorized",
            r#"{"code":"invalid_key","message":"bad key"}"#,
        )
        .await;
        let max_401_client = HttpServerChanClient::with_base_url(max_401_base);
        match max_401_client.send(max_key, &msg).await {
            ServerChanOutcome::Failed(reason) => {
                assert!(
                    reason.contains("401") && reason.contains("invalid_key"),
                    "{reason}"
                );
                assert!(!reason.contains(max_key), "key leaked: {reason}");
            }
            other => panic!("expected Failed, got {other:?}"),
        }
    }
}
