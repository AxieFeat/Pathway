# Bound selected local WebSocket write completion

## What changed

- Retain the original FIFO factories and portable session API. Add an explicitly selected tracked JVM facade with one locally outstanding complete write per peer and finite endpoint-wide staging reservations.
- Reserve a separate byte and write slot before the session copies a payload. Account each detached copy until its exact native completion, a proven pre-submit discard, or terminal stopped engine. Peer cancellation alone cannot refund a submitted detached copy or alter a newer ticket.
- Attach the caller's initial monotonic deadline to the ticket through engine completion. Publish immutable establishment and termination observations before exposing their corresponding events; distinguish local policy, deadline, cancellation, and transport/peer close. A typed reconnect request only retries an established eligible remote/transport outcome; retain the earlier integer overload.
- Check expected secure transport at actual Jetty establishment. This does not authenticate application identity. Existing certificate and hostname verification are unchanged.
- Introduce an internal native writer boundary with the normal delegate unchanged. It permits controlled delivery of the real engine callback in a local integration test, without a public fault-injection setting.

## Evidence and limits

The pinned local Jetty binaries expose asynchronous complete binary sends and close callbacks. Their observed writer path copies/retains a ByteBuffer until completion is notified; the adapter consequently cannot reclaim detached credit merely because portable session queues are released. A local callback does not prove remote delivery, application acknowledgment, TCP/kernel/TLS-buffer occupancy, or throughput. A late callback remains associated with its original credit.

Source changes and tests are reviewed locally before the separately authorized compilation and loopback verification. No WAN or production capacity claim is made.
