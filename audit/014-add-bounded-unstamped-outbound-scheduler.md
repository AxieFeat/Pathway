# Add bounded neutral pre-encoding outbound arbitration

The existing transport session remains ordered FIFO. This new optional portable
owner-confined scheduler accepts immutable caller values and conservative wire
byte reservations before the caller assigns any application order. No socket,
message codec, application schema or writer callback lives in the scheduler.

A group and each peer have separate byte and entry shares for control and
noncontrol traffic. Both hard shares include a claimed or handed-off value;
control cannot consume the whole queue and bulk cannot consume the control
reservation. Zero-byte offers still consume an entry and one scheduling credit.
Control local age is at most 200 ms, measured from the original monotonic
admission. Pending same-key replaceable values can be atomically superseded
or expire; ordinary reliable and bulk expiry, or an already claimed expiry,
terminates the arbitration peer rather than silently losing a selected write.

One exclusive selection per peer retains its original age and charge through
owner handoff and completion, dropping its immutable value reference after
handoff. A genuinely unstamped deferral preserves the lane head and original
deadline; if a newer same-key value arrived while claimed, the returned old
unstamped value is obsolete and retired exactly once. A stamped or handed-off
selection must never be deferred. Owner cancellation revokes outstanding
handles and refunds local reservations; no payload is replayed.

Ready peers are visited in stable registration rotation, independently of set
iterator order. Weighted class turns and bounded byte deficit credits give
noncontrol traffic service under sustained control while retaining short
control deadlines. When every pending head exceeds the current credits,
a bounded arithmetic credit jump avoids busy polling or deadlock. These
are deterministic arbitration rules, not a WAN latency/throughput promise.

New common tests cover byte/entry reserves, hard admission refusals, atomic
replacement and defer, held write refund, independent ready-peer progress,
weighted class service, large-head credit progress, exact fake-clock control
expiry, replaceable retirement and cancellation. The scheduler accounts for
declared bounded wire reservations and entry count, not the memory footprint
of arbitrary caller-held object graphs or external engine/kernel buffers.

Source policy and diff checks are performed separately. The actual JVM and
Wasm suites must be executed in the coordinated build; this commit does not
claim runtime success yet.
