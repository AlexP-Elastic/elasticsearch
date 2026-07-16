/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots;

import joptsimple.OptionSet;

import org.elasticsearch.cli.MockTerminal;
import org.elasticsearch.test.ESTestCase;

import static org.hamcrest.Matchers.containsString;

/**
 * Characterization tests for the command-line option validation of the cleanup commands. These exercise only the
 * {@code validate()} failure paths, which throw before any cloud client is created, so no Elasticsearch node or
 * object store is needed.
 *
 * <p>Assertions are on {@link RuntimeException} + message text so the tests are portable across the ES-decoupling
 * refactor (which changes the concrete exception type but not the messages).
 */
public class SnapshotToolValidationTests extends ESTestCase {

    private static String[] s3Args(
        String bucket,
        String basePath,
        String safetyGap,
        String parallelism,
        String region,
        String endpoint,
        String accessKey,
        String secretKey
    ) {
        return new String[] {
            "--bucket",
            bucket,
            "--base_path",
            basePath,
            "--safety_gap_millis",
            safetyGap,
            "--parallelism",
            parallelism,
            "--region",
            region,
            "--endpoint",
            endpoint,
            "--access_key",
            accessKey,
            "--secret_key",
            secretKey };
    }

    private String expectS3Failure(String... args) {
        final CleanupS3RepositoryCommand command = new CleanupS3RepositoryCommand();
        final OptionSet options = command.getParser().parse(args);
        final MockTerminal terminal = new MockTerminal();
        final RuntimeException e = expectThrows(RuntimeException.class, () -> command.execute(terminal, options));
        return e.getMessage();
    }

    private String expectGcsFailure(String... args) {
        final CleanupGCSRepositoryCommand command = new CleanupGCSRepositoryCommand();
        final OptionSet options = command.getParser().parse(args);
        final MockTerminal terminal = new MockTerminal();
        final RuntimeException e = expectThrows(RuntimeException.class, () -> command.execute(terminal, options));
        return e.getMessage();
    }

    // --- shared validation (AbstractCleanupCommand) ---

    public void testBucketRequired() {
        assertThat(
            expectS3Failure(s3Args("", "bp", "0", "1", "", "http://localhost:9000", "ak", "sk")),
            containsString("bucket option is required for cleaning up repository")
        );
    }

    public void testBasePathTrailingSlash() {
        assertThat(
            expectS3Failure(s3Args("b", "bp/", "0", "1", "", "http://localhost:9000", "ak", "sk")),
            containsString("there should be no trailing slash in the base path")
        );
    }

    public void testNegativeSafetyGap() {
        assertThat(
            expectS3Failure(s3Args("b", "bp", "-1", "1", "", "http://localhost:9000", "ak", "sk")),
            containsString("safety_gap_millis should be non-negative")
        );
    }

    public void testInvalidParallelism() {
        assertThat(
            expectS3Failure(s3Args("b", "bp", "0", "0", "", "http://localhost:9000", "ak", "sk")),
            containsString("parallelism should be at least 1")
        );
    }

    // --- S3-specific validation (CleanupS3RepositoryCommand) ---

    public void testNoRegionNoEndpoint() {
        assertThat(
            expectS3Failure(s3Args("b", "bp", "0", "1", "", "", "ak", "sk")),
            containsString("region or endpoint option is required for cleaning up S3 repository")
        );
    }

    public void testRegionAndEndpointBothSpecified() {
        assertThat(
            expectS3Failure(s3Args("b", "bp", "0", "1", "some-region", "http://localhost:9000", "ak", "sk")),
            containsString("you must not specify both region and endpoint")
        );
    }

    public void testNoAccessKey() {
        assertThat(
            expectS3Failure(s3Args("b", "bp", "0", "1", "", "http://localhost:9000", "", "sk")),
            containsString("access_key option is required for cleaning up S3 repository")
        );
    }

    public void testNoSecretKey() {
        assertThat(
            expectS3Failure(s3Args("b", "bp", "0", "1", "", "http://localhost:9000", "ak", "")),
            containsString("secret_key option is required for cleaning up S3 repository")
        );
    }

    // --- GCS-specific validation (CleanupGCSRepositoryCommand) ---

    public void testGcsNoCredentials() {
        assertThat(
            expectGcsFailure(
                "--bucket",
                "b",
                "--base_path",
                "bp",
                "--safety_gap_millis",
                "0",
                "--parallelism",
                "1",
                "--base64_credentials",
                "",
                "--endpoint",
                "",
                "--token_uri",
                ""
            ),
            containsString("base64_credentials option is required for cleaning up GCS repository")
        );
    }
}
