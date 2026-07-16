/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

import java.util.HashMap;
import java.util.Map;

/**
 * Minimal command-line option parser replacing the jopt-simple usage that came via {@code libs:elasticsearch-cli}.
 * Accepts {@code --name value} and {@code --name=value} forms only, which is all the tool's flags use.
 */
public final class CliArgs {

    private CliArgs() {}

    public static Map<String, String> parse(String[] args) {
        final Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            final String arg = args[i];
            if (arg.startsWith("--") == false) {
                throw new SnapshotToolException("expected an option starting with '--' but got [" + arg + "]");
            }
            final String body = arg.substring(2);
            final int eq = body.indexOf('=');
            if (eq >= 0) {
                options.put(body.substring(0, eq), body.substring(eq + 1));
            } else if (i + 1 < args.length) {
                options.put(body, args[++i]);
            } else {
                options.put(body, "");
            }
        }
        return options;
    }
}
