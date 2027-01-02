pub mod audiobook;
pub mod common;
pub mod ebook;
pub mod registry;

pub use audiobook::{AudiobookBayProvider, AudiobooksBeeProvider, LibriVoxProvider, MobilismProvider};
pub use common::ArchiveProvider;
pub use ebook::{
    AnnasArchiveProvider, GutenbergProvider, LibgenProvider, LibreTextsProvider,
    MemoryOfTheWorldProvider, OpenStaxProvider, RoyalLibProvider, ZLibraryProvider,
};
pub use registry::ProviderRegistry;
