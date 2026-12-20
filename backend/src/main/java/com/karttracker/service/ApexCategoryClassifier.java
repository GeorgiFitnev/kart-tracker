package com.karttracker.service;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;

final class ApexCategoryClassifier {

    private enum ColorFamily {
        RED,
        BLUE,
        GOLD,
        SILVER
    }

    private enum Scheme {
        RED_BLUE,
        BLUE_GOLD_SILVER
    }

    static Optional<String> categoryFor(String colorClass, Collection<String> observedColorClasses) {
        ColorFamily kartColor = colorFamily(colorClass);
        if (kartColor == null) return Optional.empty();

        EnumSet<ColorFamily> observed = EnumSet.noneOf(ColorFamily.class);
        for (String observedColorClass : observedColorClasses) {
            ColorFamily family = colorFamily(observedColorClass);
            if (family != null) observed.add(family);
        }

        boolean redBlueScheme = observed.contains(ColorFamily.RED) && observed.contains(ColorFamily.BLUE);
        boolean blueMedalScheme = observed.contains(ColorFamily.BLUE)
                && (observed.contains(ColorFamily.GOLD) || observed.contains(ColorFamily.SILVER));
        if (redBlueScheme == blueMedalScheme) return Optional.empty();

        Scheme scheme = redBlueScheme ? Scheme.RED_BLUE : Scheme.BLUE_GOLD_SILVER;
        return switch (scheme) {
            case RED_BLUE -> switch (kartColor) {
                case RED -> Optional.of("PRO");
                case BLUE -> Optional.of("AMATEUR");
                default -> Optional.empty();
            };
            case BLUE_GOLD_SILVER -> switch (kartColor) {
                case BLUE -> Optional.of("PRO");
                case GOLD -> Optional.of("GOLD");
                case SILVER -> Optional.of("SILVER");
                default -> Optional.empty();
            };
        };
    }

    private static ColorFamily colorFamily(String colorClass) {
        if (colorClass == null || colorClass.isBlank()) return null;
        String normalized = colorClass.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("notc")) {
            try {
                return colorFamily(Integer.parseInt(normalized.substring(4)));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return switch (normalized) {
            case "red" -> ColorFamily.RED;
            case "blue" -> ColorFamily.BLUE;
            case "gold" -> ColorFamily.GOLD;
            case "silver" -> ColorFamily.SILVER;
            default -> null;
        };
    }

    private static ColorFamily colorFamily(int rgb) {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        if (red >= 150 && red > green * 1.35 && red > blue * 1.35) return ColorFamily.RED;
        if (blue >= 150 && blue > red * 1.35 && blue > green * 1.2) return ColorFamily.BLUE;
        if (red >= 180 && green >= 100 && red > green && green > blue * 1.8) {
            return ColorFamily.GOLD;
        }
        if (red >= 120 && Math.abs(red - green) <= 20 && Math.abs(green - blue) <= 20) {
            return ColorFamily.SILVER;
        }
        return null;
    }

    private ApexCategoryClassifier() { }
}
