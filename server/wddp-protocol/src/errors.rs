use serde::{Deserialize, Serialize};
use thiserror::Error;

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Error)]
#[serde(rename_all = "snake_case")]
pub enum ErrorCode {
    #[error("Bad request syntax or parameters")]
    BadRequest,
    #[error("Requested resource was not found")]
    NotFound,
    #[error("Authentication required or failed")]
    Unauthorized,
    #[error("Permission denied for this action")]
    Forbidden,
    #[error("Rate limit or concurrent budget exceeded")]
    RateLimited,
    #[error("Provider verification required (bot challenge)")]
    VerificationRequired,
    #[error("SSRF policy violation")]
    BlockedAddress,
    #[error("Internal server error")]
    InternalError,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Error)]
#[error("{code}: {message}")]
pub struct ApiError {
    pub code: ErrorCode,
    pub message: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub details: Option<serde_json::Value>,
}

impl ApiError {
    pub fn new(code: ErrorCode, message: impl Into<String>) -> Self {
        Self {
            code,
            message: message.into(),
            details: None,
        }
    }

    pub fn with_details(code: ErrorCode, message: impl Into<String>, details: serde_json::Value) -> Self {
        Self {
            code,
            message: message.into(),
            details: Some(details),
        }
    }
}
