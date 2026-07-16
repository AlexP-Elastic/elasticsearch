/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots.tool;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Minimal, self-contained reader for the two repository blobs the snapshot tool needs to parse, so it does not
 * need to depend on {@code org.elasticsearch.repositories.RepositoryData} (and the whole x-content stack) from
 * {@code :server}.
 *
 * <p>The repository {@code index-N} blob is written and read by Elasticsearch as plain JSON (see
 * {@code BlobStoreRepository#getRepositoryData}). Its relevant shape is:
 *
 * <pre>
 * {
 *   "snapshots": [ ... ],
 *   "indices": {
 *     "&lt;index-name&gt;": { "id": "&lt;index-id&gt;", "snapshots": [ ... ], "shard_generations": [ ... ] },
 *     ...
 *   },
 *   ...
 * }
 * </pre>
 *
 * The tool only ever needs the set of referenced index ids (the {@code indices.*.id} values), which mirrors
 * {@code RepositoryData.getIndices().values().stream().map(IndexId::getId)}.
 */
public final class RepositoryIndex {

    private static final String INDICES = "indices";
    private static final String INDEX_ID = "id";
    private static final String INCOMPATIBLE_SNAPSHOTS = "incompatible-snapshots";
    private static final String NAME = "name";

    private static final JsonFactory JSON_FACTORY = new JsonFactory();

    private RepositoryIndex() {}

    /**
     * Reads the set of index ids referenced by the given {@code index-N} blob.
     */
    public static Set<String> referencedIndexIds(InputStream in) throws IOException {
        final Set<String> indexIds = new HashSet<>();
        try (JsonParser parser = JSON_FACTORY.createParser(in)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new SnapshotToolException("start object expected in index-N blob");
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                final String fieldName = parser.getCurrentName();
                parser.nextToken();
                if (INDICES.equals(fieldName)) {
                    parseIndices(parser, indexIds);
                } else {
                    parser.skipChildren();
                }
            }
        }
        return indexIds;
    }

    private static void parseIndices(JsonParser parser, Set<String> indexIds) throws IOException {
        if (parser.currentToken() != JsonToken.START_OBJECT) {
            throw new SnapshotToolException("expected object for [" + INDICES + "]");
        }
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            // field name is the index name; move to its object value
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new SnapshotToolException("expected object for index entry");
            }
            String id = null;
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                final String fieldName = parser.getCurrentName();
                parser.nextToken();
                if (INDEX_ID.equals(fieldName)) {
                    id = parser.getValueAsString();
                } else {
                    parser.skipChildren();
                }
            }
            if (id != null) {
                indexIds.add(id);
            }
        }
    }

    /**
     * Reads the snapshot names listed in a legacy {@code incompatible-snapshots} blob. The tool only cares whether
     * this list is empty, but the names are returned to preserve the diagnostic message of the original tool.
     */
    public static List<String> incompatibleSnapshotNames(InputStream in) throws IOException {
        final List<String> names = new ArrayList<>();
        try (JsonParser parser = JSON_FACTORY.createParser(in)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new SnapshotToolException("start object expected");
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                final String fieldName = parser.getCurrentName();
                if (INCOMPATIBLE_SNAPSHOTS.equals(fieldName)) {
                    if (parser.nextToken() != JsonToken.START_ARRAY) {
                        throw new SnapshotToolException("expected array for [" + fieldName + "]");
                    }
                    while (parser.nextToken() != JsonToken.END_ARRAY) {
                        names.add(snapshotName(parser));
                    }
                } else {
                    throw new SnapshotToolException("unknown field name  [" + fieldName + "]");
                }
            }
        }
        return names;
    }

    private static String snapshotName(JsonParser parser) throws IOException {
        // new format (>= 5.0): an object containing at least the snapshot name
        if (parser.currentToken() == JsonToken.START_OBJECT) {
            String name = null;
            while (parser.nextToken() != JsonToken.END_OBJECT) {
                final String fieldName = parser.getCurrentName();
                parser.nextToken();
                if (NAME.equals(fieldName)) {
                    name = parser.getValueAsString();
                }
            }
            return name;
        } else {
            // old format (pre 5.0): a bare snapshot name
            return parser.getValueAsString();
        }
    }
}
