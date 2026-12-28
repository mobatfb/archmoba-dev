package com.archmoba.colibri;

/** Solo en el hilo principal. Los plazos usan el mismo reloj que Handler. */
final class UnlockGate {
    static final long DELAY_MS = 2_000L;
    private enum Phase { NEW, LOCKED, WAITING, READY }
    private Phase phase = Phase.NEW;
    private long deadline;

    boolean locked() { return phase == Phase.LOCKED; }
    boolean waiting() { return phase == Phase.WAITING; }
    boolean ready() { return phase == Phase.READY; }
    long deadline() { return deadline; }

    void lock() {
        phase = Phase.LOCKED;
        deadline = 0;
    }

    /** Devuelve true una sola vez por ciclo para programar el aviso. */
    boolean unlocked(long now, boolean manualStart) {
        if (ready() || waiting()) return false;
        if (phase == Phase.NEW && manualStart) {
            phase = Phase.READY;
            return false;
        }
        phase = Phase.WAITING;
        deadline = now + DELAY_MS;
        return true;
    }

    /** Revalidar el bloqueo al vencer el plazo, incluso si se perdió SCREEN_OFF. */
    boolean finish(long now, boolean stillUnlocked) {
        if (!waiting()) return false;
        if (!stillUnlocked) {
            lock();
            return false;
        }
        if (now < deadline) return false;
        phase = Phase.READY;
        return true;
    }
}
