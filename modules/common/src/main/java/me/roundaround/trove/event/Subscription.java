package me.roundaround.trove.event;

// Trove SPEC §5.1: handle returned from ClientLifecycle / ScreenInput
// subscribe(...) calls. Consumers call close() to unsubscribe; the same
// shape works in try-with-resources.
//
// Structurally identical to me.roundaround.trove.observable.Subscription —
// duplicated here because the SPEC §3.4 module graph forbids `core` from
// depending on `observables`.
@FunctionalInterface
public interface Subscription extends AutoCloseable {
    @Override
    void close();
}
