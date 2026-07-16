/*
 * Copyright Elasticsearch B.V. and/or licensed to Elasticsearch B.V. under one
 * or more contributor license agreements. Licensed under the Elastic License
 * 2.0; you may not use this file except in compliance with the Elastic License
 * 2.0.
 */
package org.elasticsearch.snapshots;

import org.elasticsearch.snapshots.tool.DaemonThreadFactory;
import org.elasticsearch.snapshots.tool.RepositoryIndex;
import org.elasticsearch.snapshots.tool.SnapshotToolException;
import org.elasticsearch.snapshots.tool.Terminal;
import org.elasticsearch.snapshots.tool.Tuple;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public abstract class AbstractRepository {
    private static final long DEFAULT_SAFETY_GAP_MILLIS = 3600 * 1000;
    private static final int DEFAULT_PARALLELISM = 100;

    /** Prefix of the repository root index blobs ({@code index-N}); mirrors {@code BlobStoreRepository.INDEX_FILE_PREFIX}. */
    public static final String INDEX_FILE_PREFIX = "index-";

    protected final Terminal terminal;
    private final long safetyGapMillis;
    private final int parallelism;
    protected final String basePath;

    protected AbstractRepository(Terminal terminal, Long safetyGapMillis, Integer parallelism, String basePath) {
        this.terminal = terminal;
        this.safetyGapMillis = safetyGapMillis == null ? DEFAULT_SAFETY_GAP_MILLIS : safetyGapMillis;
        this.parallelism = parallelism == null ? DEFAULT_PARALLELISM : parallelism;
        this.basePath = basePath;
    }

    private void describeCollection(String start, Collection<?> elements) {
        terminal.println(Terminal.Verbosity.VERBOSE, start + " has " + elements.size() + " elements: " + elements);
    }

    private Set<String> getReferencedIndexIds(long indexFileGeneration) throws IOException {
        final String snapshotsIndexBlobName = fullPath(INDEX_FILE_PREFIX + indexFileGeneration);

        try (InputStream blob = getBlobInputStream(snapshotsIndexBlobName)) {
            return RepositoryIndex.referencedIndexIds(blob);
        } catch (IOException e) {
            terminal.println("Failed to read " + snapshotsIndexBlobName + " file");
            throw e;
        }
    }

    private Collection<String> getIncompatibleSnapshots() throws IOException {
        final String incompatibleSnapshotsBlobName = fullPath("incompatible-snapshots");

        try (InputStream blob = getBlobInputStream(incompatibleSnapshotsBlobName)) {
            return RepositoryIndex.incompatibleSnapshotNames(blob);
        } catch (Exception e) {
            if (isBlobNotFoundException(e)) {
                return Collections.emptyList();
            }
            throw e;
        }
    }

    public void cleanup() throws IOException {
        terminal.println(Terminal.Verbosity.VERBOSE, "Obtaining latest index file generation and creation timestamp");
        Tuple<Long, Date> latestIndexIdAndTimestamp = getLatestIndexIdAndTimestamp();
        if (latestIndexIdAndTimestamp.v1() == -1) {
            terminal.println(Terminal.Verbosity.NORMAL, "No index-N files found. Repository is empty or corrupted? Exiting");
            return;
        }
        long latestIndexId = latestIndexIdAndTimestamp.v1();
        terminal.println(Terminal.Verbosity.VERBOSE, "Latest index file generation is " + latestIndexId);
        Date indexNTimestamp = latestIndexIdAndTimestamp.v2();
        Date shiftedIndexNTimestamp = new Date(indexNTimestamp.getTime() - safetyGapMillis);
        terminal.println(Terminal.Verbosity.VERBOSE, "Latest index file creation timestamp is " + indexNTimestamp);
        terminal.println(Terminal.Verbosity.VERBOSE, "Shifted by safety gap creation timestamp is " + shiftedIndexNTimestamp);

        terminal.println(Terminal.Verbosity.VERBOSE, "Reading latest index file");
        final Set<String> referencedIndexIds = getReferencedIndexIds(latestIndexId);
        final Collection<String> incompatibleSnapshots = getIncompatibleSnapshots();
        if (incompatibleSnapshots.isEmpty() == false) {
            throw new SnapshotToolException(
                "Found incompatible snapshots which prevent a safe cleanup execution " + incompatibleSnapshots
            );
        }
        if (referencedIndexIds.isEmpty()) {
            throw new SnapshotToolException(
                "The repository data contains no references to any indices. Maybe it is from before version 5.x?"
            );
        }

        describeCollection("Set of indices referenced by index file", referencedIndexIds);

        terminal.println(Terminal.Verbosity.VERBOSE, "Listing indices/ directory");
        Set<String> allIndexIds = getAllIndexDirectoryNames();
        describeCollection("Set of indices inside indices/ directory", allIndexIds);

        Set<String> deletionCandidates = new TreeSet<>(allIndexIds);
        deletionCandidates.removeAll(referencedIndexIds);
        describeCollection("Set of deletion candidates", deletionCandidates);
        if (deletionCandidates.isEmpty()) {
            terminal.println(Terminal.Verbosity.NORMAL, "Set of deletion candidates is empty. Exiting");
            return;
        }

        final int poolSize = Math.max(1, Math.min(parallelism, deletionCandidates.size()));
        final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            poolSize,
            poolSize,
            0L,
            TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(),
            new DaemonThreadFactory("snapshot_cleanup_tool")
        );
        try {
            final List<Future<String>> orphanedFutures = new ArrayList<>();
            for (final String candidate : deletionCandidates) {
                orphanedFutures.add(executor.submit(() -> isOrphaned(candidate, shiftedIndexNTimestamp) ? candidate : null));
            }
            Set<String> orphanedIndexIds = new TreeSet<>();
            for (final Future<String> future : orphanedFutures) {
                final String orphaned = getFuture(future);
                if (orphaned != null) {
                    orphanedIndexIds.add(orphaned);
                }
            }
            describeCollection("Set of orphaned indices", orphanedIndexIds);
            if (orphanedIndexIds.isEmpty()) {
                terminal.println(Terminal.Verbosity.NORMAL, "Set of orphaned indices is empty. Exiting");
                return;
            }

            confirm(
                terminal,
                orphanedIndexIds.size()
                    + " indices have been found. Do you want to remove orphaned indices files? "
                    + "This action is NOT REVERSIBLE"
            );

            terminal.println(Terminal.Verbosity.NORMAL, "Removing " + orphanedIndexIds.size() + " orphaned indices");
            final List<Callable<Tuple<Integer, Long>>> removalTasks = new ArrayList<>();
            for (final String indexId : orphanedIndexIds) {
                removalTasks.add(() -> {
                    terminal.println(Terminal.Verbosity.NORMAL, "Removing orphaned index " + indexId);
                    Tuple<Integer, Long> countSize = deleteIndex(indexId);
                    terminal.println(
                        "Index directory " + indexId + ", files removed " + countSize.v1() + ", bytes freed " + countSize.v2()
                    );
                    return countSize;
                });
            }
            final List<Future<Tuple<Integer, Long>>> removalFutures = new ArrayList<>();
            for (final Callable<Tuple<Integer, Long>> task : removalTasks) {
                removalFutures.add(executor.submit(task));
            }
            final List<Tuple<Integer, Long>> results = new ArrayList<>();
            Exception ex = null;
            for (final Future<Tuple<Integer, Long>> future : removalFutures) {
                try {
                    results.add(getFuture(future));
                } catch (Exception e) {
                    if (ex == null) {
                        ex = e;
                    } else {
                        ex.addSuppressed(e);
                    }
                }
            }
            int totalFilesRemoved = 0;
            long totalSpaceFreed = 0L;
            for (final Tuple<Integer, Long> result : results) {
                totalFilesRemoved += result.v1();
                totalSpaceFreed += result.v2();
            }
            terminal.println(Terminal.Verbosity.NORMAL, "Total files removed: " + totalFilesRemoved);
            terminal.println(Terminal.Verbosity.NORMAL, "Total bytes freed: " + totalSpaceFreed);
            terminal.println(
                Terminal.Verbosity.NORMAL,
                "Finished removing " + results.size() + "/" + orphanedIndexIds.size() + " orphaned indices"
            );
            if (ex != null) {
                throw new SnapshotToolException(ex);
            }
        } finally {
            executor.shutdown();
            try {
                if (executor.awaitTermination(30, TimeUnit.SECONDS) == false) {
                    terminal.println(Terminal.Verbosity.NORMAL, "Unexpectedly there are still tasks running on the executor");
                }
            } catch (InterruptedException e) {
                throw new SnapshotToolException(e);
            }
        }
    }

    private static <T> T getFuture(Future<T> future) throws IOException {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SnapshotToolException(e);
        } catch (ExecutionException e) {
            final Throwable cause = e.getCause();
            if (cause instanceof IOException) {
                throw (IOException) cause;
            }
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new SnapshotToolException(cause);
        }
    }

    private boolean isOrphaned(String candidate, Date shiftedIndexNTimestamp) {
        terminal.println(Terminal.Verbosity.VERBOSE, "Reading index " + candidate + " last modification timestamp");
        Date indexTimestamp = getIndexTimestamp(candidate);

        if (indexTimestamp != null) {
            if (indexTimestamp.before(shiftedIndexNTimestamp)) {
                terminal.println(
                    Terminal.Verbosity.VERBOSE,
                    "Index "
                        + candidate
                        + " is orphaned because its modification timestamp "
                        + indexTimestamp
                        + " is less than index-N shifted timestamp "
                        + shiftedIndexNTimestamp
                );
                return true;
            } else {
                terminal.println(
                    Terminal.Verbosity.VERBOSE,
                    "Index "
                        + candidate
                        + " might not be orphaned because its modification timestamp "
                        + indexTimestamp
                        + " is gte than index-N shifted timestamp "
                        + shiftedIndexNTimestamp
                );
            }
        } else {
            terminal.println(Terminal.Verbosity.VERBOSE, "Failed to find single file in index " + candidate + " directory. " + "Skipping");
        }
        return false;
    }

    private void confirm(Terminal terminal, String msg) {
        terminal.println(Terminal.Verbosity.NORMAL, msg);
        String text = terminal.readText("Confirm [y/N] ");
        if (text.equalsIgnoreCase("y") == false) {
            throw new SnapshotToolException("Aborted by user");
        }
    }

    protected String fullPath(String path) {
        return basePath + "/" + path;
    }

    protected abstract Tuple<Long, Date> getLatestIndexIdAndTimestamp() throws IOException;

    protected abstract InputStream getBlobInputStream(String blobName);

    protected abstract boolean isBlobNotFoundException(Exception e);

    protected abstract Set<String> getAllIndexDirectoryNames();

    protected abstract Date getIndexTimestamp(String indexDirectoryName);

    protected abstract Tuple<Integer, Long> deleteIndex(String indexDirectoryName);
}
