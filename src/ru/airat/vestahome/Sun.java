package ru.airat.vestahome;

import java.util.Calendar;
import java.util.TimeZone;

/** Темно ли сейчас: высота солнца по координатам, а без них по часам. */
final class Sun {
    static boolean isDark(long now, double lat, double lon, boolean known) {
        if (!known) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(now);
            int h = c.get(Calendar.HOUR_OF_DAY);
            return h < 7 || h >= 20;
        }
        return altitude(now, lat, lon) < -3;
    }

    static double altitude(long now, double lat, double lon) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.setTimeInMillis(now);
        double hour = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0;
        double g = 2 * Math.PI / 365 * (c.get(Calendar.DAY_OF_YEAR) - 1 + (hour - 12) / 24);
        double eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g)
                - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double dec = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g)
                - 0.006758 * Math.cos(2 * g) + 0.000907 * Math.sin(2 * g);
        double ha = Math.toRadians((hour * 60 + eq + 4 * lon) / 4 - 180);
        double f = Math.toRadians(lat);
        return Math.toDegrees(Math.asin(Math.sin(f) * Math.sin(dec) + Math.cos(f) * Math.cos(dec) * Math.cos(ha)));
    }
}
