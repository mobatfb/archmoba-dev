package com.archmoba.colibri;

/** Reloj simulado en milisegundos. No requiere un emulador. */
public final class UnlockGateTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        UnlockGate gate = new UnlockGate();
        gate.unlocked(10, true);
        check(gate.ready(), "Apertura manual sin demora");
        gate.lock();
        check(!gate.ready() && !gate.waiting(), "Ocultar al bloquear");
        check(!gate.finish(60_000, false), "Encender con el PIN pendiente no muestra el botón");
        check(gate.unlocked(65_000, false), "Primer desbloqueo");
        check(!gate.unlocked(65_150, false), "Aviso de desbloqueo duplicado");
        check(!gate.unlocked(66_000, true), "Abrir ajustes no adelanta el plazo");
        check(gate.deadline() == 67_000, "Un único plazo desde el desbloqueo");
        check(!gate.finish(66_999, true) && !gate.ready(), "Aún no pasaron dos segundos");
        check(gate.finish(67_000, true) && gate.ready(), "Aparece al cumplirse dos segundos");
        check(!gate.unlocked(67_500, false), "Otro sondeo no oculta ni vuelve a programar");

        gate.lock();
        gate.unlocked(80_000, false);
        gate.lock();
        check(!gate.finish(82_000, true), "Cancelar si vuelve a bloquearse");
        gate.unlocked(82_400, false);
        check(!gate.finish(82_401, true), "Evento obsoleto dentro del nuevo plazo");
        check(!gate.finish(84_400, false) && gate.locked(), "Bloqueo detectado al vencer el plazo");
        check(gate.unlocked(90_000, false) && gate.finish(92_300, true),
                "El hilo se reanuda después del plazo");

        UnlockGate restart = new UnlockGate();
        check(restart.unlocked(0, false) && !restart.ready(), "Reinicio automático del servicio");
        check(restart.finish(2_000, true), "Recuperación desde proceso nuevo");
        for (int i = 0; i < 100; i++) {
            long now = 5_000L + 3_000L * i;
            restart.lock();
            restart.lock();
            check(restart.unlocked(now, false) && restart.finish(now + 2_000, true),
                    "Ciclo de bloqueo " + i);
        }
        System.out.println("OK: inicio, espera, cancelación, recuperación y 100 ciclos");
    }
}
