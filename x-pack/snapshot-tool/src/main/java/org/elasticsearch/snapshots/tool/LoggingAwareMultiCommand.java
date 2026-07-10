/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

import org.elasticsearch.cli.MultiCommand;

/**
 * Minimal replacement for {@code org.elasticsearch.cli.LoggingAwareMultiCommand} (which lives in {@code :server}).
 * A {@link MultiCommand} that configures logging before running any subcommand.
 */
public abstract class LoggingAwareMultiCommand extends MultiCommand {

    public LoggingAwareMultiCommand(final String description) {
        super(description, LoggingConfigurator::configureLoggingWithoutConfig);
    }
}
