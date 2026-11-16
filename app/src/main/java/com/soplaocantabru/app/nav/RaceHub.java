package com.soplaocantabru.app.nav;

import com.soplaocantabru.app.data.Race;

/**
 * Puente entre la pantalla de la prueba y el servicio de grabación.
 * Evita pasar objetos grandes por Intent y permite reabrir la carrera.
 */
public final class RaceHub {

    public static volatile Race race;
    public static volatile RouteTrack track;
    public static volatile RaceSession session;

    private RaceHub() {
    }

    public static void prepare(Race r, RouteTrack t) {
        race = r;
        track = t;
        session = null;
    }

    public static void clearSession() {
        session = null;
    }
}

