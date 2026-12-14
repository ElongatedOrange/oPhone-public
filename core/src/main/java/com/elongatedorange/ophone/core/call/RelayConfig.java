package com.elongatedorange.ophone.core.call;

import java.util.List;

public record RelayConfig(List<String> urls, String username, String credential) {
    public RelayConfig {
        urls = List.copyOf(urls);
    }

    @Override
    public String toString() {
        return "RelayConfig[urls=" + urls + ", username=" + username + "]";
    }
}
