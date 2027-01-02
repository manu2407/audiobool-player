use async_trait::async_trait;
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::sync::mpsc;
use tracing::{info, warn};
use uuid::Uuid;
use wddp_protocol::{
    SearchEvent, SearchQuery, SearchRequest, SearchResponse, SearchResult,
};

#[async_trait]
pub trait SearchProvider: Send + Sync {
    fn id(&self) -> &str;
    fn name(&self) -> &str;
    fn media_types(&self) -> Vec<String>;
    fn has_magnets(&self) -> bool;
    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String>;
    async fn resolve_magnet(
        &self,
        _result: &SearchResult,
    ) -> Result<Option<wddp_protocol::MagnetResponse>, String> {
        Ok(None)
    }
}

pub struct SearchOrchestrator {
    providers: Vec<Arc<dyn SearchProvider>>,
}

impl SearchOrchestrator {
    pub fn new(providers: Vec<Arc<dyn SearchProvider>>) -> Self {
        Self { providers }
    }

    pub async fn execute_search(
        &self,
        request: SearchRequest,
        event_sender: Option<mpsc::Sender<SearchEvent>>,
    ) -> SearchResponse {
        let search_id = format!("wddp_srch_{}", Uuid::new_v4().simple());
        let timeout_duration = Duration::from_millis(request.options.timeout_ms);
        let mut tasks = Vec::new();

        // Filter providers based on query & filters
        let active_providers: Vec<Arc<dyn SearchProvider>> = self
            .providers
            .iter()
            .filter(|p| {
                if !request.filters.sources.is_empty() {
                    request.filters.sources.iter().any(|s| s.eq_ignore_ascii_case(p.id()))
                } else {
                    true
                }
            })
            .cloned()
            .collect();

        for provider in active_providers {
            let p = provider.clone();
            let query = request.query.clone();
            let s_id = search_id.clone();
            let ev_tx = event_sender.clone();

            let task = tokio::spawn(async move {
                let start = Instant::now();
                if let Some(ref tx) = ev_tx {
                    let _ = tx
                        .send(SearchEvent::ProviderStart {
                            search_id: s_id.clone(),
                            provider: p.id().to_string(),
                        })
                        .await;
                }

                let search_future = p.search(&query);
                let result = tokio::time::timeout(timeout_duration, search_future).await;

                match result {
                    Ok(Ok(items)) => {
                        let duration = start.elapsed().as_millis() as u64;
                        if let Some(ref tx) = ev_tx {
                            let _ = tx
                                .send(SearchEvent::ProviderBatch {
                                    search_id: s_id.clone(),
                                    provider: p.id().to_string(),
                                    count: items.len(),
                                    results: items.clone(),
                                })
                                .await;

                            let _ = tx
                                .send(SearchEvent::ProviderComplete {
                                    search_id: s_id.clone(),
                                    provider: p.id().to_string(),
                                    duration_ms: duration,
                                    status: "ok".to_string(),
                                })
                                .await;
                        }
                        (p.id().to_string(), Ok(items))
                    }
                    Ok(Err(err)) => {
                        warn!(provider = p.id(), error = %err, "Provider search failed");
                        if let Some(ref tx) = ev_tx {
                            let _ = tx
                                .send(SearchEvent::ProviderError {
                                    search_id: s_id.clone(),
                                    provider: p.id().to_string(),
                                    error: err.clone(),
                                })
                                .await;
                        }
                        (p.id().to_string(), Err(err))
                    }
                    Err(_) => {
                        warn!(provider = p.id(), "Provider search timed out");
                        let err = "Timeout exceeded".to_string();
                        if let Some(ref tx) = ev_tx {
                            let _ = tx
                                .send(SearchEvent::ProviderError {
                                    search_id: s_id.clone(),
                                    provider: p.id().to_string(),
                                    error: err.clone(),
                                })
                                .await;
                        }
                        (p.id().to_string(), Err(err))
                    }
                }
            });

            tasks.push(task);
        }

        let mut all_results = Vec::new();
        let mut completed_count = 0;
        let mut failed_count = 0;

        for task in tasks {
            if let Ok((_id, res)) = task.await {
                match res {
                    Ok(items) => {
                        completed_count += 1;
                        all_results.extend(items);
                    }
                    Err(_) => {
                        failed_count += 1;
                    }
                }
            }
        }

        // Rank and score results
        let query_text = &request.query.text;
        for r in &mut all_results {
            let score = crate::ranking::score_result(
                &r.metadata.title,
                &r.metadata.author,
                r.metadata.format.as_deref(),
                r.metadata.year,
                query_text,
            );
            let band = crate::ranking::relevance_band(
                &r.metadata.title,
                &r.metadata.author,
                query_text,
            );
            r.score.confidence_score = score;
            r.score.relevance_band = band;
        }

        // Filter out completely unrelated (band 0) unless pool is empty
        let non_zero: Vec<SearchResult> = all_results.iter().filter(|r| r.score.relevance_band > 0).cloned().collect();
        let pool = if non_zero.is_empty() { all_results } else { non_zero };

        // Interleave across sources within bands and deduplicate
        let interleaved = crate::deduplication::interleave_groups(
            pool,
            |r| r.score.relevance_band,
            |r| r.provider.id.clone(),
        );
        let mut final_results = crate::deduplication::deduplicate_results(interleaved);

        // Sort primarily by relevance band descending, then score descending
        final_results.sort_by(|a, b| {
            b.score
                .relevance_band
                .cmp(&a.score.relevance_band)
                .then(b.score.confidence_score.total_cmp(&a.score.confidence_score))
        });

        if final_results.len() > request.options.max_results {
            final_results.truncate(request.options.max_results);
        }

        if let Some(ref tx) = event_sender {
            let _ = tx
                .send(SearchEvent::SearchComplete {
                    search_id: search_id.clone(),
                    total_results: final_results.len(),
                    completed_providers: completed_count,
                    failed_providers: failed_count,
                })
                .await;
        }

        info!(search_id = %search_id, total = final_results.len(), "Search complete");

        SearchResponse {
            search_id,
            completed: true,
            total: final_results.len(),
            results: final_results,
        }
    }
}
