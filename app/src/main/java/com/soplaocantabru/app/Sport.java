package com.soplaocantabru.app;

public final class Sport {

    public static final String RUN = "run";
    public static final String BIKE = "bike";
    public static final String WALK = "walk";

    private Sport() {
    }

    public static String name(String sport) {
        if (BIKE.equals(sport)) return "Bici";
        if (WALK.equals(sport)) return "Caminar";
        return "Correr";
    }

    public static String upper(String sport) {
        if (BIKE.equals(sport)) return "BICI";
        if (WALK.equals(sport)) return "CAMINAR";
        return "CORRER";
    }

    public static boolean valid(String sport) {
        return RUN.equals(sport) || BIKE.equals(sport) || WALK.equals(sport);
    }

    public static String[] all() {
        return new String[]{RUN, BIKE, WALK};
    }
}
