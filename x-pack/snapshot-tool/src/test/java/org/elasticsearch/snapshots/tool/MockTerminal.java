/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Test double for {@link Terminal} that captures printed output and replays queued input, replacing the
 * {@code org.elasticsearch.cli.MockTerminal} the tests previously used.
 */
public class MockTerminal extends Terminal {

    private final StringWriter buffer;
    private final Deque<String> textInputs = new ArrayDeque<>();

    private MockTerminal(StringWriter buffer) {
        super(null, new PrintWriter(buffer));
        this.buffer = buffer;
    }

    public MockTerminal() {
        this(new StringWriter());
    }

    public void addTextInput(String input) {
        textInputs.add(input);
    }

    @Override
    public String readText(String prompt) {
        return textInputs.isEmpty() ? "" : textInputs.removeFirst();
    }

    public String getOutput() {
        return buffer.toString();
    }
}
