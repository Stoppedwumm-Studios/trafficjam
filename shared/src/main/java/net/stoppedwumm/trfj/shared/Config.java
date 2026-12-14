package net.stoppedwumm.trfj.shared;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** File settings with TRAFFICJAM_ environment overrides. */
public final class Config {
    private final Properties values = new Properties();

    public Config(String[] args) throws IOException {
        if (args.length > 1) throw new IllegalArgumentException("Expected zero or one properties file");
        if (args.length == 1) {
            try (var in = Files.newInputStream(Path.of(args[0]))) { values.load(in); }
        }
    }

    public String get(String key, String fallback) {
        return System.getenv().getOrDefault("TRAFFICJAM_" + key, values.getProperty(key, fallback)).trim();
    }

    public String required(String key) {
        String value = get(key, "");
        if (value.isEmpty()) throw new IllegalArgumentException("Missing " + key);
        return value;
    }

    public int number(String key, int fallback, int min, int max) {
        int value = Integer.parseInt(get(key, Integer.toString(fallback)));
        if (value < min || value > max) throw new IllegalArgumentException("Invalid " + key);
        return value;
    }

    public int port(String key, int fallback) {
        return number(key, fallback, 1, 65535);
    }

    public boolean flag(String key, boolean fallback) {
        return switch (get(key, Boolean.toString(fallback))) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("Invalid boolean " + key);
        };
    }

    public String token() {
        String token = required("TOKEN");
        if (token.length() < 16 || token.length() > 1024) {
            throw new IllegalArgumentException("TOKEN must be 16-1024 characters");
        }
        return token;
    }
}
