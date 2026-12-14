package com.elongatedorange.ophone.core.online;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

public final class OnlineConfig {
    public static final String DEFAULT_URL = "wss://ophone.elongatedorange.com/ws";
    public static final String PRIVACY_URL = "https://ophone.elongatedorange.com/privacy",
            TERMS_URL = "https://ophone.elongatedorange.com/terms";
    static final String DEV_URL = "ws://localhost:8787/ws";
    static final String PLAIN_WS_IGNORED = "Ignoring an unencrypted ws:// server override: outside development only"
            + " wss:// or a loopback ws:// address is used.";
    private static final Pattern IPV4_LOOPBACK = Pattern.compile("127(\\.[0-9]{1,3}){3}");

    private OnlineConfig() {}

    public static URI resolve(String systemProperty, Path overrideFile, boolean devEnvironment) {
        return resolve(systemProperty, overrideFile, devEnvironment, w -> { });
    }

    public static URI resolve(String systemProperty, Path overrideFile, boolean devEnvironment,
                              Consumer<String> warn) {
        boolean[] ignored = new boolean[1];
        URI chosen = allowed(parse(systemProperty), devEnvironment, ignored);
        if (chosen == null) {
            chosen = allowed(parse(firstNonBlankLine(overrideFile)), devEnvironment, ignored);
        }
        if (ignored[0]) {
            try {
                warn.accept(PLAIN_WS_IGNORED);
            } catch (RuntimeException e) {
            }
        }
        return chosen != null ? chosen : URI.create(devEnvironment ? DEV_URL : DEFAULT_URL);
    }

    private static URI allowed(URI uri, boolean devEnvironment, boolean[] ignored) {
        if (uri == null || devEnvironment || !uri.getScheme().equalsIgnoreCase("ws") || isLoopback(uri.getHost())) {
            return uri;
        }
        ignored[0] = true;
        return null;
    }

    static boolean isLoopback(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("localhost") || h.equals("[::1]") || IPV4_LOOPBACK.matcher(h).matches();
    }

    private static String firstNonBlankLine(Path file) {
        if (file == null) {
            return null;
        }
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            List<String> lines = Files.readAllLines(file);
            for (String line : lines) {
                if (!line.isBlank()) {
                    return line;
                }
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
        return null;
    }

    private static URI parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            URI uri = new URI(value.strip());
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((scheme.equals("ws") || scheme.equals("wss")) && uri.getHost() != null) {
                return uri;
            }
        } catch (URISyntaxException e) {
            return null;
        }
        return null;
    }
}
