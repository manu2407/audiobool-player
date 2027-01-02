use std::collections::{HashMap, VecDeque};
use wddp_protocol::SearchResult;

/// Interleaves groups by source within contiguous relevance/ranking groups.
/// Faithfully reproduces RaveBSD's interleaveGroups().
pub fn interleave_groups<T, K, S, FK, FS>(sorted: Vec<T>, key_fn: FK, source_fn: FS) -> Vec<T>
where
    K: PartialEq + Clone,
    S: std::hash::Hash + Eq + Clone,
    FK: Fn(&T) -> K,
    FS: Fn(&T) -> S,
    T: Clone,
{
    let mut out = Vec::new();
    let mut i = 0;

    while i < sorted.len() {
        let k = key_fn(&sorted[i]);
        let mut j = i;
        while j < sorted.len() && key_fn(&sorted[j]) == k {
            j += 1;
        }

        // Group by source within the current contiguous group slice
        let mut queues: HashMap<S, VecDeque<T>> = HashMap::new();
        let mut source_order = Vec::new();

        for item in &sorted[i..j] {
            let src = source_fn(item);
            if !queues.contains_key(&src) {
                source_order.push(src.clone());
            }
            queues.entry(src).or_default().push_back(item.clone());
        }

        // Interleave across sources in this group
        let mut any_left = true;
        while any_left {
            any_left = false;
            for src in &source_order {
                if let Some(queue) = queues.get_mut(src) {
                    if let Some(item) = queue.pop_front() {
                        out.push(item);
                        any_left = true;
                    }
                }
            }
        }

        i = j;
    }

    out
}

/// Deduplicates search results based on canonical (title | author | provider | format) keys.
pub fn deduplicate_results(results: Vec<SearchResult>) -> Vec<SearchResult> {
    let mut seen = std::collections::HashSet::new();
    let mut out = Vec::new();

    for r in results {
        let title_clean = crate::normalize::fold(&r.metadata.title);
        let author_clean = crate::normalize::fold(&r.metadata.author);
        let provider_id = r.provider.id.to_lowercase();
        let format_id = r.metadata.format.as_deref().unwrap_or("").to_lowercase();

        let key = format!("{}|{}|{}|{}", title_clean, author_clean, provider_id, format_id);
        if seen.insert(key) {
            out.push(r);
        }
    }

    out
}
