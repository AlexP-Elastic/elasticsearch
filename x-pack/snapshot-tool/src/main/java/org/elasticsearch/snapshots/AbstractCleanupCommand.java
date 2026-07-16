/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots;

import joptsimple.OptionParser;
import joptsimple.OptionSet;
import joptsimple.OptionSpec;

import org.elasticsearch.cli.Command;
import org.elasticsearch.cli.Terminal;
import org.elasticsearch.snapshots.tool.LoggingConfigurator;
import org.elasticsearch.snapshots.tool.SnapshotToolException;
import org.elasticsearch.snapshots.tool.Strings;

public abstract class AbstractCleanupCommand extends Command {
    protected final OptionSpec<Long> safetyGapMillisOption;
    protected final OptionSpec<Integer> parallelismOption;
    protected final OptionSpec<String> bucketOption;
    protected final OptionSpec<String> basePathOption;

    public AbstractCleanupCommand(String description) {
        super(description, LoggingConfigurator::configureLoggingWithoutConfig);

        bucketOption = parser.accepts("bucket", "Bucket name").withRequiredArg();

        basePathOption = parser.accepts("base_path", "Base path").withRequiredArg();

        safetyGapMillisOption = parser.accepts("safety_gap_millis", "Safety gap to account for clock drift")
            .withRequiredArg()
            .ofType(Long.class);

        parallelismOption = parser.accepts("parallelism", "How many threads to use to talk to cloud provider")
            .withRequiredArg()
            .ofType(Integer.class);
    }

    // package-private for testing
    OptionParser getParser() {
        return parser;
    }

    // public fo testing
    @Override
    public void execute(Terminal terminal, OptionSet options) throws Exception {
        validate(options);
        AbstractRepository repository = newRepository(terminal, options);

        repository.cleanup();
    }

    protected abstract AbstractRepository newRepository(Terminal terminal, OptionSet options) throws Exception;

    protected void validate(OptionSet options) {
        String bucket = bucketOption.value(options);
        if (Strings.isNullOrEmpty(bucket)) {
            throw new SnapshotToolException("bucket option is required for cleaning up repository");
        }

        String basePath = basePathOption.value(options);
        if (basePath.endsWith("/")) {
            throw new SnapshotToolException("there should be no trailing slash in the base path");
        }

        Long safetyGapMillis = safetyGapMillisOption.value(options);

        if (safetyGapMillis != null && safetyGapMillis < 0L) {
            throw new SnapshotToolException("safety_gap_millis should be non-negative");
        }

        Integer parallelism = parallelismOption.value(options);
        if (parallelism != null && parallelism < 1) {
            throw new SnapshotToolException("parallelism should be at least 1");
        }
    }
}
