package com.projectseele.farview;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Turns the XZ rows of a small-pack far view back into LZ4, in place. Each row says which of the two it is and Distant
 * Horizons reads both, so the database is whole after every commit: stopping, a crash or a power cut costs at most the
 * batch in hand, and the next run goes on with the rows that are still XZ. The marker goes only after every row has
 * been read back and matches what was packed.
 * <p>
 * One thread does all the SQL; the workers only decode and encode. At most three rows a worker are in memory.
 */
public class FarViewUnpacker
{
    public enum State { READY, RUNNING, DONE, STOPPED, NO_SPACE, FAILED }

    /** Free space wanted beyond the database's own growth: its write-ahead log and some air for the game. */
    private static final long SPARE_BYTES = 1L << 29;
    private static final long BATCH_BYTES = 48L << 20;
    private static final int MAX_WORKERS = 8;
    /** Reading a row back costs about this much of converting it. */
    private static final double CHECK_COST = 0.3;
    private static final String SELECT = "SELECT CompressionMode,LastModifiedUnixDateTime,Data,ColumnGenerationStep,ColumnWorldCompressionMode,Mapping FROM FullData WHERE rowid=?";
    /** The last two conditions leave a row alone that somebody else wrote after it was read. */
    private static final String UPDATE = "UPDATE FullData SET Data=?,ColumnGenerationStep=?,ColumnWorldCompressionMode=?,Mapping=?,CompressionMode="
            + FarViewCodec.LZ4 + " WHERE rowid=? AND CompressionMode=" + FarViewCodec.XZ + " AND LastModifiedUnixDateTime=?";

    private final List<Path> markers;
    private final List<FarViewMarker> packed = new ArrayList<>();
    private final int workers;
    private volatile State state = State.READY;
    private volatile boolean stop;
    private volatile double work, done, rateFrom;
    private volatile long rateSince;
    private volatile long neededBytes, freeBytes;
    private volatile String failure = "";
    private int converted, refused;

    private record Id(long row, long key) {}
    private record Stored(Id id, int mode, long modified, byte[][] blobs) {}
    /** A null result is a row left as it was. */
    private record Ready(Stored row, byte[][] lz4) {}

    /** @param processors logical processors of the machine; two cores, so four of these, stay free */
    public FarViewUnpacker(List<Path> markers, int processors)
    {
        this.markers = List.copyOf(markers);
        workers = Math.max(1, Math.min(MAX_WORKERS, processors - 5));
    }

    /** Markers with their database below the game folder's Distant_Horizons_server_data/SERVER/LEVEL; none but in the small pack. */
    public static List<Path> markers(Path gameDirectory) throws IOException
    {
        Path root = gameDirectory.resolve("Distant_Horizons_server_data");
        if (!Files.isDirectory(root)) return List.of();
        try (var files = Files.find(root, 3, (path, attributes) -> attributes.isRegularFile() && path.endsWith(FarViewMarker.NAME)))
        {
            return files.filter(marker -> Files.exists(database(marker))).sorted().toList();
        }
    }

    public State state()
    {
        return state;
    }

    public double progress()
    {
        return work <= 0 ? 0 : Math.min(1, done / work);
    }

    /** Seconds left, or -1 while there is nothing to judge by. */
    public long secondsLeft()
    {
        double seconds = (System.nanoTime() - rateSince) / 1e9, moved = done - rateFrom;
        return rateSince == 0 || seconds < 3 || moved <= 0 ? -1 : Math.round((work - done) / moved * seconds);
    }

    /** Disk space a NO_SPACE run asked for and found. */
    public long neededBytes()
    {
        return neededBytes;
    }

    public long freeBytes()
    {
        return freeBytes;
    }

    public String failure()
    {
        return failure;
    }

    /** Ends the run after the batch in hand. */
    public void stop()
    {
        stop = true;
    }

    /** Blocks until the work is done, stopped or given up; never throws for a failed run. */
    public State run(ClassLoader loader)
    {
        state = State.RUNNING;
        State end;
        ExecutorService pool = Executors.newFixedThreadPool(workers, task -> {
            Thread thread = new Thread(task, "SEELE far view unpack");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
        try
        {
            end = run(new FarViewCodec(loader), pool);
        }
        // LinkageError and OutOfMemoryError included: whatever goes wrong here, the player must get into the game
        catch (Throwable problem)
        {
            failure = problem.getMessage() == null ? problem.toString() : problem.getMessage();
            problem(problem);
            end = failure.contains("SQLITE_FULL") && measured() ? State.NO_SPACE : State.FAILED;
        }
        pool.shutdownNow();
        return state = end;
    }

    private State run(FarViewCodec codec, ExecutorService pool) throws Exception
    {
        double total = 0;
        for (Path marker : markers)
        {
            packed.add(FarViewMarker.read(marker));
            total += packed.get(packed.size() - 1).rawBytes * (1 + CHECK_COST);
        }
        work = total;
        measure();
        if (freeBytes < neededBytes) return State.NO_SPACE;
        var own = ThreadLocal.withInitial(codec::worker);
        for (int i = 0; i < markers.size(); i++)
        {
            Path database = database(markers.get(i));
            if (!Files.isWritable(database)) throw new IOException("Read-only: " + database);
            FarViewMarker marker = packed.get(i);
            if (!convert(codec, marker, database, pool, own) || !check(codec, marker, database, pool, own)) return State.STOPPED;
            if (refused > 0) throw new IOException(refused + " far view rows failed their check");
            Files.delete(markers.get(i));
        }
        return State.DONE;
    }

    private void measure() throws IOException
    {
        long needed = SPARE_BYTES;
        for (int i = 0; i < packed.size(); i++) needed += Math.max(0, packed.get(i).lz4Bytes - Files.size(database(markers.get(i))));
        neededBytes = needed;
        freeBytes = usableSpace(markers.get(0));
    }

    /** The space as it is after the disk filled up under the run. */
    private boolean measured()
    {
        try
        {
            measure();
            return true;
        }
        catch (IOException unknown)
        {
            return false;
        }
    }

    private static Path database(Path marker)
    {
        return marker.resolveSibling("DistantHorizons.sqlite");
    }

    /** False if stopped. */
    private boolean convert(FarViewCodec codec, FarViewMarker marker, Path database, ExecutorService pool, ThreadLocal<FarViewCodec.Worker> own) throws Exception
    {
        try (Connection connection = codec.connect(database); Statement statement = connection.createStatement())
        {
            statement.execute("PRAGMA cache_size=-32768");
            opened(statement);
            List<Id> ids = ids(statement);
            connection.setAutoCommit(false);
            try (PreparedStatement select = connection.prepareStatement(SELECT); PreparedStatement update = connection.prepareStatement(UPDATE))
            {
                var waiting = new ArrayDeque<Future<Ready>>();
                long batch = 0;
                rateSince = 0;
                for (Id id : ids)
                {
                    if (stop) break;
                    Stored row = read(select, id);
                    if (row == null || row.mode != FarViewCodec.XZ)
                    {
                        done += marker.raw(id.key);
                        continue;
                    }
                    // Rows an earlier run finished go by at disk speed and say nothing about the time left.
                    if (rateSince == 0) startRate();
                    waiting.add(pool.submit(() -> convert(own.get(), marker, row)));
                    if (waiting.size() >= workers * 3) batch += write(update, marker, waiting.poll());
                    if (batch < BATCH_BYTES) continue;
                    connection.commit();
                    batch = 0;
                }
                while (!stop && !waiting.isEmpty()) write(update, marker, waiting.poll());
                connection.commit();
            }
            catch (Throwable problem)
            {
                try
                {
                    connection.rollback();
                }
                catch (SQLException secondary)
                {
                    problem.addSuppressed(secondary);
                }
                throw problem;
            }
            connection.setAutoCommit(true);
            statement.execute("PRAGMA wal_checkpoint(TRUNCATE)");
        }
        return !stop;
    }

    private Ready convert(FarViewCodec.Worker worker, FarViewMarker marker, Stored row)
    {
        try
        {
            FarViewCodec.Converted result = worker.toLz4(row.blobs);
            if (marker.accepts(row.id.key, row.modified, result.digest())) return new Ready(row, result.blobs());
            problem(new IOException("Far view row " + Long.toHexString(row.id.key) + " is not the one that was packed"));
        }
        catch (IOException | RuntimeException damaged)
        {
            problem(damaged);
        }
        return new Ready(row, null);
    }

    private long write(PreparedStatement update, FarViewMarker marker, Future<Ready> next) throws Exception
    {
        Ready ready = get(next);
        long bytes = 0;
        if (ready.lz4 != null)
        {
            for (int i = 0; i < FarViewCodec.BLOBS; i++)
            {
                update.setBytes(1 + i, ready.lz4[i]);
                if (ready.lz4[i] != null) bytes += ready.lz4[i].length;
            }
            update.setLong(5, ready.row.id.row);
            update.setLong(6, ready.row.modified);
            converted += update.executeUpdate();
        }
        done += marker.raw(ready.row.id.key);
        return bytes;
    }

    /** Every row read back from the file through a new connection; false if stopped. */
    private boolean check(FarViewCodec codec, FarViewMarker marker, Path database, ExecutorService pool, ThreadLocal<FarViewCodec.Worker> own) throws Exception
    {
        if (stop) return false;
        try (Connection connection = codec.connect(database); Statement statement = connection.createStatement())
        {
            List<Id> ids = ids(statement);
            var waiting = new ArrayDeque<Future<Boolean>>();
            startRate();
            try (PreparedStatement select = connection.prepareStatement(SELECT))
            {
                for (Id id : ids)
                {
                    if (stop) return false;
                    Stored row = read(select, id);
                    if (row != null) waiting.add(pool.submit(() -> good(own.get(), marker, row)));
                    if (waiting.size() >= workers * 3 && !get(waiting.poll())) refused++;
                    done += marker.raw(id.key) * CHECK_COST;
                }
                while (!waiting.isEmpty()) if (!get(waiting.poll())) refused++;
            }
        }
        return true;
    }

    private static boolean good(FarViewCodec.Worker worker, FarViewMarker marker, Stored row)
    {
        try
        {
            return row.mode != FarViewCodec.XZ && marker.accepts(row.id.key, row.modified, worker.digest(row.blobs, row.mode));
        }
        catch (IOException | RuntimeException damaged)
        {
            return false;
        }
    }

    /** Row numbers in file order. The key's index holds them; the table itself would have to be read in full. */
    private static List<Id> ids(Statement statement) throws SQLException
    {
        var ids = new ArrayList<Id>();
        try (var rows = statement.executeQuery("SELECT rowid,DetailLevel,PosX,PosZ FROM FullData INDEXED BY sqlite_autoindex_FullData_1"))
        {
            while (rows.next()) ids.add(new Id(rows.getLong(1), FarViewMarker.key(rows.getInt(2), rows.getInt(3), rows.getInt(4))));
        }
        ids.sort(Comparator.comparingLong(Id::row));
        return ids;
    }

    private static Stored read(PreparedStatement select, Id id) throws SQLException
    {
        select.setLong(1, id.row);
        try (var row = select.executeQuery())
        {
            if (!row.next()) return null;
            byte[][] blobs = new byte[FarViewCodec.BLOBS][];
            for (int i = 0; i < blobs.length; i++) blobs[i] = row.getBytes(3 + i);
            return new Stored(id, row.getInt(1), row.getLong(2), blobs);
        }
    }

    private static <T> T get(Future<T> next) throws Exception
    {
        try
        {
            return next.get();
        }
        catch (ExecutionException failed)
        {
            if (failed.getCause() instanceof Exception cause) throw cause;
            throw failed;
        }
    }

    private void startRate()
    {
        rateFrom = done;
        rateSince = System.nanoTime();
    }

    public int converted()
    {
        return converted;
    }

    protected long usableSpace(Path beside) throws IOException
    {
        return Files.getFileStore(beside).getUsableSpace();
    }

    /** For tests: the connection about to be written through. */
    protected void opened(Statement statement) throws SQLException {}

    /** A row that could not be converted, or what ended the run; from any thread. */
    protected void problem(Throwable problem) {}
}
