/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots;

import org.elasticsearch.snapshots.tool.CliArgs;
import org.elasticsearch.snapshots.tool.SnapshotToolException;
import org.elasticsearch.snapshots.tool.Strings;
import org.elasticsearch.snapshots.tool.Terminal;

import java.util.Map;

public abstract class AbstractCleanupCommand {

    /**
     * Parses the given {@code --name value} arguments, validates them and runs the cleanup.
     */
    public final void run(Terminal terminal, String... args) throws Exception {
        final Map<String, String> options = CliArgs.parse(args);
        validate(options);
        final AbstractRepository repository = newRepository(terminal, options);
        repository.cleanup();
    }

    protected abstract AbstractRepository newRepository(Terminal terminal, Map<String, String> options) throws Exception;

    protected void validate(Map<String, String> options) {
        if (Strings.isNullOrEmpty(options.get("bucket"))) {
            throw new SnapshotToolException("bucket option is required for cleaning up repository");
        }

        final String basePath = options.get("base_path");
        if (basePath != null && basePath.endsWith("/")) {
            throw new SnapshotToolException("there should be no trailing slash in the base path");
        }

        final Long safetyGapMillis = getLong(options, "safety_gap_millis");
        if (safetyGapMillis != null && safetyGapMillis < 0L) {
            throw new SnapshotToolException("safety_gap_millis should be non-negative");
        }

        final Integer parallelism = getInteger(options, "parallelism");
        if (parallelism != null && parallelism < 1) {
            throw new SnapshotToolException("parallelism should be at least 1");
        }
    }

    protected static Long getLong(Map<String, String> options, String name) {
        final String value = options.get(name);
        if (Strings.isNullOrEmpty(value)) {
            return null;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new SnapshotToolException(name + " must be a number but was [" + value + "]");
        }
    }

    protected static Integer getInteger(Map<String, String> options, String name) {
        final String value = options.get(name);
        if (Strings.isNullOrEmpty(value)) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new SnapshotToolException(name + " must be a number but was [" + value + "]");
        }
    }
}
