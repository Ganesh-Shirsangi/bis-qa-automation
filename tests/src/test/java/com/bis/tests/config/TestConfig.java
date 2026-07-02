package com.bis.tests.config;

public final class TestConfig {

    public static final String API_BASE_URL =
            System.getProperty("bis.baseUrl", "http://localhost:8080");

    public static final String SFTP_HOST =
            System.getProperty("bis.sftp.host", "localhost");

    public static final int SFTP_PORT =
            Integer.parseInt(System.getProperty("bis.sftp.port", "2222"));

    public static final String SFTP_USER =
            System.getProperty("bis.sftp.user", "bonduser");

    // NOTE: credentials are provided here for local evaluation convenience only.
    // In a production setup these would be supplied via environment variables
    // or a secrets manager, never hardcoded in source.
    public static final String SFTP_PASSWORD =
            System.getProperty("bis.sftp.password", "bondpass");
    


    public static final String SFTP_REMOTE_DIR =
            System.getProperty("bis.sftp.remoteDir", "/upload/bonds");

    public static final String INV_001 = "INV-001";
    public static final String INV_002 = "INV-002";
    public static final String INV_003 = "INV-003";
    public static final String INV_004 = "INV-004";
    public static final String INV_005 = "INV-005";

    private TestConfig() {
    }
}