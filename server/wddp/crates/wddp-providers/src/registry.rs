use std::sync::Arc;
use wddp_core::orchestrator::SearchProvider;
use wddp_protocol::{ProviderDescriptor, ProviderStatus};

pub struct ProviderRegistry {
    providers: Vec<Arc<dyn SearchProvider>>,
}

impl ProviderRegistry {
    pub fn new() -> Self {
        Self {
            providers: Vec::new(),
        }
    }

    pub fn register(&mut self, provider: Arc<dyn SearchProvider>) {
        self.providers.push(provider);
    }

    pub fn get_all(&self) -> Vec<Arc<dyn SearchProvider>> {
        self.providers.clone()
    }

    pub fn get_by_id(&self, id: &str) -> Option<Arc<dyn SearchProvider>> {
        self.providers
            .iter()
            .find(|p| p.id().eq_ignore_ascii_case(id))
            .cloned()
    }

    pub fn get_descriptors(&self) -> Vec<ProviderDescriptor> {
        self.providers
            .iter()
            .map(|p| ProviderDescriptor {
                id: p.id().to_string(),
                name: p.name().to_string(),
                media_types: p.media_types(),
                status: ProviderStatus::Online,
                has_magnets: p.has_magnets(),
                latency_ms: None,
            })
            .collect()
    }
}

impl Default for ProviderRegistry {
    fn default() -> Self {
        Self::new()
    }
}
