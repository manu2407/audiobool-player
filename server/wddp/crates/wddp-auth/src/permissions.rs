use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Role {
    Admin,
    User,
    Visitor,
    None,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum AccessMode {
    Private,
    Family,
    Public,
}

impl Default for AccessMode {
    fn default() -> Self {
        Self::Private
    }
}

pub struct AccessPolicy;

impl AccessPolicy {
    pub fn can_search(role: Role, mode: AccessMode) -> bool {
        match mode {
            AccessMode::Public => true,
            AccessMode::Family => role == Role::Admin || role == Role::User,
            AccessMode::Private => true, // In private mode, search is open unless locked
        }
    }

    pub fn can_access_library(role: Role) -> bool {
        role == Role::Admin || role == Role::User
    }

    pub fn can_modify_settings(role: Role) -> bool {
        role == Role::Admin
    }
}
