/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.config.Configurator;

/**
 * Minimal replacement for {@code org.elasticsearch.cli.CommandLoggingConfigurator} so the snapshot tool does not
 * need to depend on {@code :server} (whose {@code LogConfigurator} pulls in a large chunk of Elasticsearch).
 *
 * <p>Log4j2 falls back to a console appender when no configuration file is present, so all we need to do here is
 * honour the {@code es.logger.level} system property the original tool respected.
 */
public final class LoggingConfigurator {

    private LoggingConfigurator() {}

    public static void configureLoggingWithoutConfig() {
        final String loggerLevel = System.getProperty("es.logger.level", Level.INFO.name());
        Configurator.setRootLevel(Level.toLevel(loggerLevel, Level.INFO));
    }
}
