/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

/**
 * Minimal self-contained replacement for {@code org.elasticsearch.ElasticsearchException} (and
 * {@code ElasticsearchParseException}) so the snapshot tool does not need to depend on {@code :server}.
 * Only the constructors and {@link #getMessage()} behaviour the tool and its tests rely on are provided.
 */
public class SnapshotToolException extends RuntimeException {

    public SnapshotToolException(String message) {
        super(message);
    }

    public SnapshotToolException(String message, Throwable cause) {
        super(message, cause);
    }

    public SnapshotToolException(Throwable cause) {
        super(cause);
    }
}
