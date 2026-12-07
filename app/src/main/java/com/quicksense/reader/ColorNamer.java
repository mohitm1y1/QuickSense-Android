package com.quicksense.reader;

/** Turns an RGB colour into a plain spoken name. */
final class ColorNamer {
    private ColorNamer() {}

    static String name(int r, int g, int b) {
        float[] hsv = new float[3];
        android.graphics.Color.RGBToHSV(r, g, b, hsv);
        float hue = hsv[0], s = hsv[1], v = hsv[2];
        if (v < 0.12f) return "black";
        if (s < 0.12f) {
            if (v > 0.9f) return "white";
            if (v > 0.65f) return "light gray";
            if (v > 0.35f) return "gray";
            return "dark gray";
        }
        String base;
        if (hue < 15 || hue >= 345) base = "red";
        else if (hue < 40) base = (v < 0.65f) ? "brown" : "orange";
        else if (hue < 65) base = (v < 0.6f) ? "olive" : "yellow";
        else if (hue < 90) base = "lime green";
        else if (hue < 150) base = "green";
        else if (hue < 185) base = "teal";
        else if (hue < 205) base = "cyan";
        else if (hue < 255) base = "blue";
        else if (hue < 285) base = "purple";
        else if (hue < 315) base = "magenta";
        else base = "pink";
        if (base.equals("brown") || base.equals("olive")) return base;
        if (base.equals("red") && s < 0.45f && v > 0.7f) return "pink";
        if (base.equals("orange") && s < 0.5f) return "peach";
        String prefix = "";
        if (v < 0.35f) prefix = "dark ";
        else if (v > 0.85f && s < 0.5f) prefix = "light ";
        else if (s < 0.4f && v > 0.55f) prefix = "pale ";
        return prefix + base;
    }
}
