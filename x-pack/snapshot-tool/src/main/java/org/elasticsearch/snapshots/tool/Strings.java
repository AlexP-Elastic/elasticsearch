/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

import java.util.Collection;

/**
 * Minimal self-contained replacement for the handful of {@code org.elasticsearch.common.Strings} helpers the
 * snapshot tool uses, so it does not need to depend on {@code :server}.
 */
public final class Strings {

    private Strings() {}

    public static boolean isNullOrEmpty(String s) {
        return s == null || s.isEmpty();
    }

    public static boolean hasLength(String s) {
        return s != null && s.length() > 0;
    }

    public static String[] toStringArray(Collection<String> collection) {
        return collection.toArray(new String[0]);
    }
}
