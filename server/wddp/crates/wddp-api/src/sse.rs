use axum::response::sse::{Event, KeepAlive, Sse};
use futures::stream::Stream;
use std::convert::Infallible;
use tokio::sync::mpsc;
use tokio_stream::wrappers::ReceiverStream;
use tokio_stream::StreamExt;
use wddp_protocol::SearchEvent;

pub fn sse_response(
    rx: mpsc::Receiver<SearchEvent>,
) -> Sse<impl Stream<Item = Result<Event, Infallible>>> {
    let stream = ReceiverStream::new(rx).map(|ev| {
        let (event_type, json_data) = match &ev {
            SearchEvent::ProviderStart { .. } => ("provider_start", serde_json::to_string(&ev).unwrap()),
            SearchEvent::ProviderBatch { .. } => ("provider_batch", serde_json::to_string(&ev).unwrap()),
            SearchEvent::ProviderComplete { .. } => ("provider_complete", serde_json::to_string(&ev).unwrap()),
            SearchEvent::ProviderError { .. } => ("provider_error", serde_json::to_string(&ev).unwrap()),
            SearchEvent::SearchComplete { .. } => ("search_complete", serde_json::to_string(&ev).unwrap()),
        };
        Ok(Event::default().event(event_type).data(json_data))
    });

    Sse::new(stream).keep_alive(KeepAlive::default())
}
