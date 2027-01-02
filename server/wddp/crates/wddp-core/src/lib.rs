pub mod deduplication;
pub mod normalize;
pub mod orchestrator;
pub mod query;
pub mod ranking;

pub use deduplication::{deduplicate_results, interleave_groups};
pub use normalize::{fold, parse_filesize_bytes, royallib_unit_char};
pub use orchestrator::SearchOrchestrator;
pub use query::{isbn_of, parse_search_opts, SearchQueryParts};
pub use ranking::{relevance, relevance_band, score_result, token_coverage};
