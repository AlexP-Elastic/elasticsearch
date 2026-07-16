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

import java.util.Map;

public class CleanupS3RepositoryCommand extends AbstractCleanupCommand {

    @Override
    protected AbstractRepository newRepository(Terminal terminal, Map<String, String> options) {
        return new S3Repository(
            terminal,
            getLong(options, "safety_gap_millis"),
            getInteger(options, "parallelism"),
            options.get("bucket"),
            options.get("base_path"),
            options.get("access_key"),
            options.get("secret_key"),
            options.get("endpoint"),
            options.get("region")
        );
    }

    @Override
    protected void validate(Map<String, String> options) {
        super.validate(options);

        final String region = options.get("region");
        final String endpoint = options.get("endpoint");

        if (Strings.isNullOrEmpty(region) && Strings.isNullOrEmpty(endpoint)) {
            throw new SnapshotToolException("region or endpoint option is required for cleaning up S3 repository");
        }

        if (Strings.isNullOrEmpty(region) == false && Strings.isNullOrEmpty(endpoint) == false) {
            throw new SnapshotToolException("you must not specify both region and endpoint");
        }

        if (Strings.isNullOrEmpty(options.get("access_key"))) {
            throw new SnapshotToolException("access_key option is required for cleaning up S3 repository");
        }

        if (Strings.isNullOrEmpty(options.get("secret_key"))) {
            throw new SnapshotToolException("secret_key option is required for cleaning up S3 repository");
        }
    }
}
