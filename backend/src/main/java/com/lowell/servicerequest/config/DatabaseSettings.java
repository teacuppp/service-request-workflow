package com.lowell.servicerequest.config;

import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/** The expected identity is independent of the identity reported by the connection. */
public record DatabaseSettings(String jdbcUrl, Identity identity, String sslMode, Path truststoreFile,
                               String truststoreSha256, Path truststorePasswordFile, Path passwordFile) {

    private static final String PREFIX = "workflow.database.";
    private static final Pattern ENDPOINT =
            Pattern.compile("jdbc:mysql://127\\.0\\.0\\.1:([1-9][0-9]{0,4})/([A-Za-z0-9_]{1,64})");
    private static final Pattern UUID = Pattern.compile("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    private static final Pattern HOST = Pattern.compile("[a-z0-9][a-z0-9.-]{0,252}");

    public static DatabaseSettings bind(Environment environment, String profile) {
        try {
            return Binder.get(environment).bind(PREFIX + profile, DatabaseSettings.class)
                    .orElseThrow(() -> new BeanInitializationException("Guarded database configuration is required."));
        } catch (RuntimeException failure) {
            // Spring's binding diagnostics can include a local path or a supplied property value.
            throw new BeanInitializationException("Missing or invalid guarded database configuration.");
        }
    }

    public DatabaseSettings {
        if (jdbcUrl == null || identity == null) {
            throw new IllegalArgumentException("An explicit JDBC URL and expected identity are required.");
        }
        var endpoint = ENDPOINT.matcher(jdbcUrl);
        if (!endpoint.matches() || Integer.parseInt(endpoint.group(1)) > 65535
                || !identity.schema().equals(endpoint.group(2))) {
            throw new IllegalArgumentException("Use a loopback MySQL URL for the expected schema without query options.");
        }
        if (!"VERIFY_IDENTITY".equals(sslMode) || truststoreSha256 == null
                || !truststoreSha256.matches("[a-f0-9]{64}")) {
            throw new IllegalArgumentException("VERIFY_IDENTITY and a lowercase SHA-256 truststore pin are required.");
        }
        if (truststoreFile == null || truststorePasswordFile == null || passwordFile == null) {
            throw new IllegalArgumentException("Separate truststore and password files are required.");
        }
    }

    public record Identity(String schema, String username, String accountHost, String serverUuid) {
        public Identity {
            if (schema == null || !schema.matches("[A-Za-z0-9_]{1,64}")
                    || username == null || !username.matches("[A-Za-z0-9_]{1,32}")
                    || username.toLowerCase(Locale.ROOT).equals("root")
                    || accountHost == null || !HOST.matcher(accountHost).matches()
                    || accountHost.endsWith(".") || accountHost.contains("..")
                    || serverUuid == null || !UUID.matcher(serverUuid).matches()
                    || serverUuid.equals("00000000-0000-0000-0000-000000000000")) {
                throw new IllegalArgumentException("A valid schema, exact non-root account and server UUID are required.");
            }
        }

        public String account() {
            return username + "@" + accountHost;
        }

        public String grantee() {
            return " TO `" + username + "`@`" + accountHost + "`";
        }
    }
}
