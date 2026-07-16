/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots;

import org.elasticsearch.snapshots.tool.SnapshotToolException;
import org.elasticsearch.snapshots.tool.Strings;
import org.elasticsearch.snapshots.tool.Terminal;

import java.io.IOException;
import java.net.URISyntaxException;
import java.security.GeneralSecurityException;
import java.util.Map;

public class CleanupGCSRepositoryCommand extends AbstractCleanupCommand {

    @Override
    protected void validate(Map<String, String> options) {
        super.validate(options);

        if (Strings.isNullOrEmpty(options.get("base64_credentials"))) {
            throw new SnapshotToolException("base64_credentials option is required for cleaning up GCS repository");
        }
    }

    @Override
    protected AbstractRepository newRepository(Terminal terminal, Map<String, String> options) throws IOException, GeneralSecurityException,
        URISyntaxException {
        return new GCSRepository(
            terminal,
            getLong(options, "safety_gap_millis"),
            getInteger(options, "parallelism"),
            options.get("bucket"),
            options.get("base_path"),
            options.get("base64_credentials"),
            options.get("endpoint"),
            options.get("token_uri")
        );
    }
}
