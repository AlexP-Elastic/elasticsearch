/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots;

import org.elasticsearch.snapshots.tool.LoggingConfigurator;
import org.elasticsearch.snapshots.tool.SuppressForbidden;
import org.elasticsearch.snapshots.tool.Terminal;

import java.util.Arrays;

public final class SnapshotToolCli {

    private SnapshotToolCli() {}

    @SuppressForbidden(reason = "a CLI tool sets the process exit code via System.exit")
    public static void main(String[] args) {
        LoggingConfigurator.configureLoggingWithoutConfig();
        System.exit(run(Terminal.DEFAULT, args));
    }

    // package-private for testing
    static int run(Terminal terminal, String[] args) {
        if (args.length == 0) {
            printHelp(terminal);
            return 1;
        }
        final String subcommand = args[0];
        if (subcommand.equals("-h") || subcommand.equals("--help")) {
            printHelp(terminal);
            return 0;
        }

        final AbstractCleanupCommand command;
        switch (subcommand) {
            case "cleanup_s3":
                command = new CleanupS3RepositoryCommand();
                break;
            case "cleanup_gcs":
                command = new CleanupGCSRepositoryCommand();
                break;
            default:
                terminal.println("ERROR: unknown command [" + subcommand + "]");
                printHelp(terminal);
                return 1;
        }

        try {
            command.run(terminal, Arrays.copyOfRange(args, 1, args.length));
            return 0;
        } catch (Exception e) {
            terminal.println("ERROR: " + e.getMessage());
            return 1;
        }
    }

    private static void printHelp(Terminal terminal) {
        terminal.println("Tool to work with repositories and snapshots");
        terminal.println("");
        terminal.println("Commands:");
        terminal.println("  cleanup_s3   Cleanup orphaned segment files from an S3 repository");
        terminal.println("  cleanup_gcs  Cleanup orphaned segment files from a GCS repository");
    }
}
