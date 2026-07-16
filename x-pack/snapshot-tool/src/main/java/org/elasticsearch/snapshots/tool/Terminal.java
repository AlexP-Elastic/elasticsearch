/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/**
 * Minimal console abstraction replacing {@code org.elasticsearch.cli.Terminal}, so the tool no longer needs
 * {@code libs:elasticsearch-cli}. Supports the small surface the tool uses: leveled {@code println} and a
 * confirmation {@code readText} prompt. Tests subclass this to capture output and feed input.
 */
public class Terminal {

    public enum Verbosity {
        SILENT,
        NORMAL,
        VERBOSE
    }

    public static final Terminal DEFAULT = createSystemTerminal();

    @SuppressForbidden(reason = "a console CLI tool legitimately reads from System.in and writes to System.out")
    private static Terminal createSystemTerminal() {
        return new Terminal(
            new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
            new PrintWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8), true)
        );
    }

    private final BufferedReader reader;
    private final PrintWriter writer;
    private Verbosity verbosity = Verbosity.NORMAL;

    public Terminal(BufferedReader reader, PrintWriter writer) {
        this.reader = reader;
        this.writer = writer;
    }

    public final void setVerbosity(Verbosity verbosity) {
        this.verbosity = verbosity;
    }

    public final void println(CharSequence msg) {
        println(Verbosity.NORMAL, msg);
    }

    public final void println(Verbosity verbosity, CharSequence msg) {
        if (verbosity.ordinal() <= this.verbosity.ordinal()) {
            writer.println(msg);
            writer.flush();
        }
    }

    public String readText(String prompt) {
        writer.print(prompt);
        writer.flush();
        try {
            final String line = reader.readLine();
            return line == null ? "" : line;
        } catch (IOException e) {
            throw new SnapshotToolException("failed to read from the terminal", e);
        }
    }
}
