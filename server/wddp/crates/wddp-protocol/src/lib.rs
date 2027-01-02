pub mod errors;
pub mod requests;
pub mod responses;
pub mod schemas;

pub use errors::{ApiError, ErrorCode};
pub use requests::{MediaType, SearchFilters, SearchOptions, SearchQuery, SearchRequest};
pub use responses::{SearchEvent, SearchResponse};
pub use schemas::{
    ApiKeyRecord, CapabilitiesResponse, CreateApiKeyRequest, CreateApiKeyResponse, LibraryItem,
    LibraryItemInput, MagnetResponse, NormalizedMetadata, ProviderDescriptor, ProviderHealthStatus,
    ProviderInfo, ProviderStatus, ReadingStatus, ResultAvailability, ResultLinks, ScoreInfo,
    SearchResult, StatusResponse, PROTOCOL_VERSION,
};
