/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

/**
 * Minimal self-contained replacement for the {@code org.elasticsearch.ExceptionsHelper#unwrap} helper the
 * snapshot tool uses, so it does not need to depend on {@code :server}.
 */
public final class Exceptions {

    private Exceptions() {}

    /**
     * Walks the cause chain of {@code t} and returns the first throwable that is an instance of {@code clazz},
     * or {@code null} if none is found.
     */
    public static Throwable unwrap(Throwable t, Class<? extends Throwable> clazz) {
        int counter = 0;
        Throwable result = t;
        while (result != null) {
            if (clazz.isInstance(result)) {
                return result;
            }
            // guard against self-referential / cyclic cause chains
            if (result.getCause() == result || counter++ > 10) {
                return null;
            }
            result = result.getCause();
        }
        return null;
    }
}
