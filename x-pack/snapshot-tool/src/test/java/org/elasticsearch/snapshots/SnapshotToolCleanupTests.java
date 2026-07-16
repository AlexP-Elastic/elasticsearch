/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots;

import org.elasticsearch.snapshots.tool.MockTerminal;
import org.elasticsearch.snapshots.tool.Terminal;
import org.elasticsearch.snapshots.tool.Tuple;
import org.elasticsearch.test.ESTestCase;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.hamcrest.Matchers.containsString;

/**
 * Characterization tests for the snapshot-tool cleanup orchestration ({@link AbstractRepository#cleanup()}) that do
 * not spin up an Elasticsearch node. The storage layer is faked with an in-memory {@link FakeRepository}, and the
 * {@code index-N} repository blob is fed from a golden fixture captured in the real (JSON) repository format.
 *
 * <p>These tests are written against the known-good tool and are intended to be portable across the ES-decoupling
 * refactor: they deliberately assert on {@link RuntimeException} + message text rather than any concrete exception
 * type, and only touch the tool's stable seam ({@link AbstractRepository} + terminal output).
 */
public class SnapshotToolCleanupTests extends ESTestCase {

    private static final String BASE_PATH = "test";
    private static final long GEN = 5L;
    // The golden index-N references these two index ids (indices.*.id).
    private static final String REF_A = "idx-a-id";
    private static final String REF_B = "idx-b-id";

    private byte[] golden;
    private byte[] goldenEmpty;
    private byte[] goldenIncompatible;

    @Override
    public void setUp() throws Exception {
        super.setUp();
        golden = readResource("golden-index-n.json");
        goldenEmpty = readResource("golden-index-n-empty.json");
        goldenIncompatible = readResource("golden-incompatible-snapshots.json");
    }

    private byte[] readResource(String name) throws IOException {
        try (InputStream in = getClass().getResourceAsStream(name)) {
            assertNotNull("missing test resource " + name, in);
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] buffer = new byte[1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private MockTerminal newTerminal(String confirmInput) {
        final MockTerminal terminal = new MockTerminal();
        terminal.setVerbosity(Terminal.Verbosity.VERBOSE);
        if (confirmInput != null) {
            terminal.addTextInput(confirmInput);
        }
        return terminal;
    }

    public void testNoIndexNFiles() throws Exception {
        final MockTerminal terminal = newTerminal(null);
        final FakeRepository repo = new FakeRepository(terminal, 0L, 1, BASE_PATH);
        repo.setLatest(-1L, null);

        repo.cleanup();

        assertThat(terminal.getOutput(), containsString("No index-N files found. Repository is empty or corrupted? Exiting"));
        assertTrue(repo.deleted().isEmpty());
    }

    public void testNothingToClean() throws Exception {
        final MockTerminal terminal = newTerminal(null);
        final FakeRepository repo = new FakeRepository(terminal, 0L, 4, BASE_PATH);
        repo.setLatest(GEN, new Date(1_000_000L));
        repo.putBlob(indexNName(), golden);
        // indices/ directory contains only the referenced indices -> nothing to delete
        repo.addIndexDir(REF_A, new Date(1_000_000L), 0, 0L);
        repo.addIndexDir(REF_B, new Date(1_000_000L), 0, 0L);

        repo.cleanup();

        assertThat(terminal.getOutput(), containsString("Set of deletion candidates is empty. Exiting"));
        assertTrue(repo.deleted().isEmpty());
    }

    public void testOrphansRemovedAfterConfirm() throws Exception {
        final MockTerminal terminal = newTerminal("y");
        final FakeRepository repo = new FakeRepository(terminal, 0L, 4, BASE_PATH);
        repo.setLatest(GEN, new Date(1_000_000L));
        repo.putBlob(indexNName(), golden);
        repo.addIndexDir(REF_A, new Date(1_000_000L), 0, 0L);
        repo.addIndexDir(REF_B, new Date(1_000_000L), 0, 0L);
        // Two orphaned dirs, older than the index-N timestamp -> orphaned with a zero safety gap.
        repo.addIndexDir("orphan1", new Date(500_000L), 3, 30L);
        repo.addIndexDir("orphan2", new Date(500_000L), 2, 20L);

        repo.cleanup();

        final String out = terminal.getOutput();
        assertThat(out, containsString("Set of deletion candidates has 2 elements: [orphan1, orphan2]"));
        assertThat(out, containsString("Set of orphaned indices has 2 elements: [orphan1, orphan2]"));
        assertThat(out, containsString("This action is NOT REVERSIBLE"));
        assertThat(out, containsString("Removing orphaned index orphan1"));
        assertThat(out, containsString("Removing orphaned index orphan2"));
        assertThat(out, containsString("Total files removed: 5"));
        assertThat(out, containsString("Total bytes freed: 50"));
        assertThat(out, containsString("Finished removing 2/2 orphaned indices"));
        assertEquals(new TreeSet<>(Arrays.asList("orphan1", "orphan2")), repo.deleted());
    }

    public void testAbortLeavesEverything() throws Exception {
        final MockTerminal terminal = newTerminal("n");
        final FakeRepository repo = new FakeRepository(terminal, 0L, 4, BASE_PATH);
        repo.setLatest(GEN, new Date(1_000_000L));
        repo.putBlob(indexNName(), golden);
        repo.addIndexDir(REF_A, new Date(1_000_000L), 0, 0L);
        repo.addIndexDir(REF_B, new Date(1_000_000L), 0, 0L);
        repo.addIndexDir("orphan1", new Date(500_000L), 3, 30L);

        final RuntimeException e = expectThrows(RuntimeException.class, repo::cleanup);
        assertThat(e.getMessage(), containsString("Aborted by user"));
        assertThat(terminal.getOutput(), containsString("This action is NOT REVERSIBLE"));
        assertTrue("nothing should be deleted on abort", repo.deleted().isEmpty());
    }

    public void testSafetyGapProtectsRecentlyModifiedDirs() throws Exception {
        // safety gap of 100_000ms; index-N at 1_000_000 -> shifted cutoff at 900_000.
        final MockTerminal terminal = newTerminal("y");
        final FakeRepository repo = new FakeRepository(terminal, 100_000L, 4, BASE_PATH);
        repo.setLatest(GEN, new Date(1_000_000L));
        repo.putBlob(indexNName(), golden);
        repo.addIndexDir(REF_A, new Date(1_000_000L), 0, 0L);
        repo.addIndexDir(REF_B, new Date(1_000_000L), 0, 0L);
        // Older than the cutoff -> orphaned.
        repo.addIndexDir("oldOrphan", new Date(800_000L), 1, 10L);
        // Within the safety gap (between cutoff and index-N) -> protected, NOT orphaned.
        repo.addIndexDir("recentDir", new Date(950_000L), 1, 10L);

        repo.cleanup();

        final String out = terminal.getOutput();
        assertThat(out, containsString("Set of deletion candidates has 2 elements: [oldOrphan, recentDir]"));
        assertThat(out, containsString("Set of orphaned indices has 1 elements: [oldOrphan]"));
        assertEquals(new TreeSet<>(Arrays.asList("oldOrphan")), repo.deleted());
    }

    public void testIncompatibleSnapshotsBlockCleanup() {
        final MockTerminal terminal = newTerminal(null);
        final FakeRepository repo = new FakeRepository(terminal, 0L, 4, BASE_PATH);
        repo.setLatest(GEN, new Date(1_000_000L));
        repo.putBlob(indexNName(), golden);
        repo.putBlob(BASE_PATH + "/incompatible-snapshots", goldenIncompatible);
        repo.addIndexDir(REF_A, new Date(1_000_000L), 0, 0L);
        repo.addIndexDir("orphan1", new Date(500_000L), 1, 10L);

        final RuntimeException e = expectThrows(RuntimeException.class, repo::cleanup);
        assertThat(e.getMessage(), containsString("Found incompatible snapshots which prevent a safe cleanup execution"));
        assertTrue(repo.deleted().isEmpty());
    }

    public void testEmptyRepositoryDataRejected() {
        final MockTerminal terminal = newTerminal(null);
        final FakeRepository repo = new FakeRepository(terminal, 0L, 4, BASE_PATH);
        repo.setLatest(GEN, new Date(1_000_000L));
        repo.putBlob(indexNName(), goldenEmpty);
        repo.addIndexDir("orphan1", new Date(500_000L), 1, 10L);

        final RuntimeException e = expectThrows(RuntimeException.class, repo::cleanup);
        assertThat(e.getMessage(), containsString("The repository data contains no references to any indices"));
        assertTrue(repo.deleted().isEmpty());
    }

    private static String indexNName() {
        return BASE_PATH + "/index-" + GEN;
    }

    /** Exception used by the fake to signal a missing blob, mirroring a cloud provider's "not found". */
    private static final class FakeBlobNotFoundException extends RuntimeException {
        FakeBlobNotFoundException(String blobName) {
            super("blob not found: " + blobName);
        }
    }

    /** In-memory {@link AbstractRepository} implementation for driving {@link AbstractRepository#cleanup()}. */
    private static final class FakeRepository extends AbstractRepository {
        private final Map<String, byte[]> blobs = new HashMap<>();
        private final Set<String> indexDirs = new TreeSet<>();
        private final Map<String, Date> indexTimestamps = new HashMap<>();
        private final Map<String, Tuple<Integer, Long>> deleteResults = new HashMap<>();
        private final Set<String> deleted = new TreeSet<>();
        private long latestGen = -1L;
        private Date latestTimestamp;

        FakeRepository(Terminal terminal, Long safetyGapMillis, Integer parallelism, String basePath) {
            super(terminal, safetyGapMillis, parallelism, basePath);
        }

        void setLatest(long gen, Date timestamp) {
            this.latestGen = gen;
            this.latestTimestamp = timestamp;
        }

        void putBlob(String name, byte[] bytes) {
            blobs.put(name, bytes);
        }

        void addIndexDir(String name, Date timestamp, int fileCount, long size) {
            indexDirs.add(name);
            indexTimestamps.put(name, timestamp);
            deleteResults.put(name, Tuple.tuple(fileCount, size));
        }

        Set<String> deleted() {
            return deleted;
        }

        @Override
        protected Tuple<Long, Date> getLatestIndexIdAndTimestamp() {
            return Tuple.tuple(latestGen, latestTimestamp);
        }

        @Override
        protected InputStream getBlobInputStream(String blobName) {
            final byte[] bytes = blobs.get(blobName);
            if (bytes == null) {
                throw new FakeBlobNotFoundException(blobName);
            }
            return new ByteArrayInputStream(bytes);
        }

        @Override
        protected boolean isBlobNotFoundException(Exception e) {
            return e instanceof FakeBlobNotFoundException;
        }

        @Override
        protected Set<String> getAllIndexDirectoryNames() {
            return new TreeSet<>(indexDirs);
        }

        @Override
        protected Date getIndexTimestamp(String indexDirectoryName) {
            return indexTimestamps.get(indexDirectoryName);
        }

        @Override
        protected Tuple<Integer, Long> deleteIndex(String indexDirectoryName) {
            deleted.add(indexDirectoryName);
            indexDirs.remove(indexDirectoryName);
            return deleteResults.getOrDefault(indexDirectoryName, Tuple.tuple(0, 0L));
        }
    }
}
