package com.bis.tests.util;

import com.bis.tests.config.TestConfig;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

public final class SftpUploader {

    private SftpUploader() {
    }

    public static void upload(String fileName, String csvContent) throws Exception {
        JSch jsch = new JSch();
        Session session = jsch.getSession(TestConfig.SFTP_USER, TestConfig.SFTP_HOST, TestConfig.SFTP_PORT);
        session.setPassword(TestConfig.SFTP_PASSWORD);

        Properties config = new Properties();
        config.put("StrictHostKeyChecking", "no");
        session.setConfig(config);
        session.connect(10_000);

        ChannelSftp channel = (ChannelSftp) session.openChannel("sftp");
        channel.connect(10_000);

        try {
            channel.cd(TestConfig.SFTP_REMOTE_DIR);
            byte[] bytes = csvContent.getBytes(StandardCharsets.UTF_8);
            channel.put(new ByteArrayInputStream(bytes), fileName);
        } finally {
            channel.disconnect();
            session.disconnect();
        }
    }
}