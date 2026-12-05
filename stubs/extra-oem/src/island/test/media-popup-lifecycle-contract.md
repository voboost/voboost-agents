# External media popup lifecycle

The Island fixture exercises the production agent across Android session registration and OEM view and island boundaries.

- When stop overlaps an in-flight session registration, stop drains the main-thread registration and removes the exact listener and watched controller callback before completing.
- A rejected or throwing attach restores the previous text and drawable. A previous accepted popup retains its hide deadline when a replacement fails.
- The exact accepted client and item stay owned until OEM acknowledges detach, confirms absence, or visibly takes over. A failed stop surfaces cleanup pending and a repeated stop retries that ownership.
- Session evaluation watches the first eligible controller, including when the deduplication key matches the last shown track. A preceding ineligible controller with the same key cannot replace that watch.

`MediaPopupOemChainTest` is the host evidence. OEM hooks, media-session access and island behavior still require a target runtime.
