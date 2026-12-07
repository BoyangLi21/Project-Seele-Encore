import com.projectseele.farview.FarViewCodec;
import com.projectseele.farview.FarViewMarker;
import com.projectseele.farview.FarViewUnpacker;
import org.tukaani.xz.BasicArrayCache;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZ;
import org.tukaani.xz.XZInputStream;
import org.tukaani.xz.XZOutputStream;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The small client pack's far view: a Distant Horizons 2.3.4 database with every row recompressed to XZ, and the marker
 * that has the mod turn it back into LZ4 on the player's machine (com.projectseele.farview).
 * <pre>
 *   java -Xmx4g -cp "MOD.jar;DistantHorizons-2.3.4-b-1.20.1-fabric-forge.jar" tools/far_view_xz/FarViewXz.java
 *     pack  SOURCE.sqlite FOLDER [threads] [fast]   writes FOLDER/DistantHorizons.sqlite, far_view_xz.seele, report.json
 *     prove FOLDER SOURCE.sqlite WORK [processors]  converts a copy back with the mod's own code and compares every row
 * </pre>
 * SOURCE is opened immutable: nothing is written to it or beside it, and no game may have it open. The marker is written
 * only after every row has been read back and equals the source.
 */
public class FarViewXz
{
    static final String[] BLOBS = {"Data", "ColumnGenerationStep", "ColumnWorldCompressionMode", "Mapping"};
    static final String BLOB_LIST = String.join(",", BLOBS);
    static final FarViewCodec CODEC = codec();
    static final ThreadLocal<FarViewCodec.Worker> WORKER = ThreadLocal.withInitial(CODEC::worker), SECOND = ThreadLocal.withInitial(CODEC::worker);
    static final ThreadLocal<BasicArrayCache> ARRAYS = ThreadLocal.withInitial(BasicArrayCache::new);

    record Key(int detail, int x, int z)
    {
        long packed()
        {
            return FarViewMarker.key(detail, x, z);
        }
    }

    static FarViewCodec codec()
    {
        try
        {
            return new FarViewCodec(FarViewXz.class.getClassLoader());
        }
        catch (ReflectiveOperationException failure)
        {
            throw new IllegalStateException("Distant Horizons " + FarViewCodec.DH_VERSION + " must be on the class path", failure);
        }
    }

    public static void main(String[] a) throws Exception
    {
        if (a.length >= 3 && a[0].equals("pack"))
            pack(Path.of(a[1]), Path.of(a[2]), a.length > 3 ? Integer.parseInt(a[3]) : Runtime.getRuntime().availableProcessors() - 4, a.length > 4 && a[4].equals("fast"));
        else if (a.length >= 4 && a[0].equals("prove"))
            prove(Path.of(a[1]), Path.of(a[2]), Path.of(a[3]), a.length > 4 ? Integer.parseInt(a[4]) : Runtime.getRuntime().availableProcessors());
        else throw new IllegalArgumentException("pack SOURCE.sqlite FOLDER [threads] [fast] | prove FOLDER SOURCE.sqlite WORK [processors]");
    }

    static void pack(Path source, Path folder, int threads, boolean fast) throws Exception
    {
        Files.createDirectories(folder);
        Path target = folder.resolve("DistantHorizons.sqlite"), partial = folder.resolve("DistantHorizons.sqlite.partial");
        if (Files.exists(target) || Files.exists(partial)) throw new IOException("Keep the existing output: " + folder);
        long size = Files.size(source), time = Files.getLastModifiedTime(source).toMillis(), started = System.nanoTime();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<FarViewMarker.Row> rows;
        try (Connection connection = CODEC.connect(partial); Statement s = connection.createStatement())
        {
            s.execute("PRAGMA journal_mode=OFF");
            s.execute("PRAGMA synchronous=OFF");
            attach(s, source);
            var tables = strings(s, "SELECT name FROM source.sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'");
            for (String sql : strings(s, "SELECT sql FROM source.sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")) s.execute(sql);
            for (String table : tables) if (!table.equals("FullData")) s.execute("INSERT INTO main." + table + " SELECT * FROM source." + table);
            compress(connection, pool, threads, fast);
            for (String sql : strings(s, "SELECT sql FROM source.sqlite_master WHERE type='index' AND sql IS NOT NULL")) s.execute(sql);
            s.execute("DETACH source");
            s.execute("VACUUM");
            // as DH leaves its databases
            s.execute("PRAGMA journal_mode=WAL");
        }
        double packSeconds = seconds(started);
        started = System.nanoTime();
        var lz4Blobs = new AtomicLong();
        rows = verify(partial, source, pool, threads, lz4Blobs);
        pool.shutdown();
        if (Files.size(source) != size || Files.getLastModifiedTime(source).toMillis() != time) throw new IOException("The source changed while it was packed");
        // Whole pages: a row leaves part of its last overflow page empty and takes part of a table page. A source with
        // rows that are XZ already is smaller than what the player ends up with, so its own size says nothing.
        long lz4Bytes = lz4Blobs.get() + rows.size() * 4096L + (32 << 20);
        FarViewMarker.write(folder.resolve(FarViewMarker.NAME), lz4Bytes, rows);
        Files.move(partial, target);
        String report = String.format("{%n \"source\": \"%s\",%n \"source_bytes\": %d,%n \"source_sha256\": \"%s\",%n \"lz4_bytes_expected\": %d,%n \"xz_bytes\": %d,%n \"xz_sha256\": \"%s\",%n"
                        + " \"rows\": %d,%n \"pack_seconds\": %.0f,%n \"verify_seconds\": %.0f,%n \"threads\": %d,%n \"fast\": %b%n}%n",
                source.toAbsolutePath().toString().replace('\\', '/'), size, sha256(source), lz4Bytes, Files.size(target), sha256(target), rows.size(), packSeconds, seconds(started), threads, fast);
        Files.writeString(folder.resolve("report.json"), report);
        System.out.print(report);
    }

    static void attach(Statement s, Path source) throws SQLException, IOException
    {
        Path wal = Path.of(source + "-wal");
        if (Files.exists(wal) && Files.size(wal) > 0) throw new IOException("The source has an unmerged WAL, a game may be running: " + wal);
        s.execute("ATTACH '" + source.toAbsolutePath().toUri().toString().replace("'", "''") + "?immutable=1' AS source");
    }

    static List<String> strings(Statement s, String sql) throws SQLException
    {
        var result = new ArrayList<String>();
        try (ResultSet r = s.executeQuery(sql))
        {
            while (r.next()) result.add(r.getString(1));
        }
        return result;
    }

    static List<String> otherColumns(Statement s) throws SQLException
    {
        var columns = strings(s, "SELECT name FROM pragma_table_info('FullData')");
        columns.removeAll(Arrays.asList(BLOBS));
        columns.remove("CompressionMode");
        return columns;
    }

    static List<Key> keys(Statement s, String database) throws SQLException
    {
        var keys = new ArrayList<Key>();
        try (ResultSet r = s.executeQuery("SELECT DetailLevel,PosX,PosZ FROM " + database + ".FullData INDEXED BY sqlite_autoindex_FullData_1"))
        {
            while (r.next()) keys.add(new Key(r.getInt(1), r.getInt(2), r.getInt(3)));
        }
        return keys;
    }

    static void compress(Connection connection, ExecutorService pool, int threads, boolean fast) throws Exception
    {
        try (Statement s = connection.createStatement(); Statement scan = connection.createStatement())
        {
            var others = otherColumns(s);
            String columns = String.join(",", others);
            int total = Integer.parseInt(strings(s, "SELECT count(*) FROM source.FullData").get(0)), count = 0;
            connection.setAutoCommit(false);
            record Row(long id, Object[] values, byte[][] blobs) {}
            var waiting = new ArrayDeque<Future<Row>>();
            try (PreparedStatement insert = connection.prepareStatement("INSERT INTO main.FullData(rowid," + BLOB_LIST + ",CompressionMode," + columns + ") VALUES(?,?,?,?,?," + FarViewCodec.XZ + ",?".repeat(others.size()) + ")");
                 ResultSet r = scan.executeQuery("SELECT rowid," + BLOB_LIST + ",CompressionMode," + columns + " FROM source.FullData ORDER BY rowid"))
            {
                for (boolean more = true; more || !waiting.isEmpty(); )
                {
                    if (more && (more = r.next()))
                    {
                        long id = r.getLong(1);
                        int mode = r.getInt(6);
                        byte[][] blobs = new byte[BLOBS.length][];
                        for (int i = 0; i < blobs.length; i++) blobs[i] = r.getBytes(2 + i);
                        Object[] values = new Object[others.size()];
                        for (int i = 0; i < values.length; i++) values[i] = r.getObject(7 + i);
                        waiting.add(pool.submit(() -> {
                            for (int i = 0; i < blobs.length; i++) if (blobs[i] != null) blobs[i] = xz(WORKER.get().decode(blobs[i], mode), fast);
                            return new Row(id, values, blobs);
                        }));
                    }
                    if (more && waiting.size() < threads * 8) continue;
                    if (waiting.isEmpty()) break;
                    Row row = waiting.poll().get();
                    insert.setLong(1, row.id);
                    for (int i = 0; i < BLOBS.length; i++) insert.setBytes(2 + i, row.blobs[i]);
                    for (int i = 0; i < row.values.length; i++) insert.setObject(6 + i, row.values[i]);
                    insert.executeUpdate();
                    if (++count % 5000 == 0) System.out.println("packed " + count + " of " + total);
                }
            }
            connection.commit();
            connection.setAutoCommit(true);
        }
    }

    /** Flushed and not finished, as DH writes its own rows. */
    static byte[] xz(FarViewCodec.Bytes raw, boolean fast) throws IOException
    {
        // Measured on the R66 GeoFront rows: normal mode with matches of full length is 13% smaller than DH's preset 3,
        // which preset 6 and 9 (shorter nice length) do not beat. Literals and positions at 2-byte alignment save 0.5%.
        var options = new LZMA2Options(3);
        if (!fast)
        {
            options.setMode(LZMA2Options.MODE_NORMAL);
            options.setDepthLimit(48);
        }
        options.setLcLp(3, 1);
        options.setPb(1);
        // The reader allocates the dictionary, so none larger than the row needs; few sizes, as DH's array cache warns above ten.
        options.setDictSize(raw.size() <= 1 << 12 ? 1 << 12 : raw.size() <= 1 << 16 ? 1 << 16 : raw.size() <= 1 << 20 ? 1 << 20 : 1 << 22);
        var out = new ByteArrayOutputStream();
        try (var stream = new XZOutputStream(out, options, XZ.CHECK_NONE, ARRAYS.get()))
        {
            stream.write(raw.array(), 0, raw.size());
            stream.flush();
            return out.toByteArray();
        }
    }

    interface Compare
    {
        FarViewMarker.Row row(Key key, long modified, byte[][] left, int leftMode, byte[][] right, int rightMode) throws IOException;
    }

    /** Every row of both databases by key: the other columns in SQL, the four blobs through the given comparison. */
    static List<FarViewMarker.Row> compare(Path database, Path source, ExecutorService pool, int threads, Compare compare) throws Exception
    {
        try (Connection connection = CODEC.connect(database); Statement s = connection.createStatement())
        {
            attach(s, source);
            for (String table : strings(s, "SELECT name FROM source.sqlite_master WHERE type='table'"))
            {
                String columns = table.equals("FullData") ? String.join(",", otherColumns(s)) : "*";
                for (String[] way : new String[][]{{"main", "source"}, {"source", "main"}})
                {
                    String count = strings(s, "SELECT count(*) FROM (SELECT " + columns + " FROM " + way[0] + "." + table + " EXCEPT SELECT " + columns + " FROM " + way[1] + "." + table + ")").get(0);
                    if (!count.equals("0")) throw new IOException(table + ": " + count + " rows only in " + way[0]);
                }
            }
            String names = "SELECT name||sql FROM %s.sqlite_master WHERE sql IS NOT NULL ORDER BY 1";
            if (!strings(s, names.formatted("main")).equals(strings(s, names.formatted("source")))) throw new IOException("The schemas differ");
            if (!strings(s, "PRAGMA main.integrity_check").equals(List.of("ok"))) throw new IOException("integrity_check failed: " + database);
            var keys = keys(s, "source");
            if (keys.size() != keys(s, "main").size()) throw new IOException("Row counts differ");
            var rows = new ArrayList<FarViewMarker.Row>();
            var waiting = new ArrayDeque<Future<FarViewMarker.Row>>();
            String select = "SELECT CompressionMode,LastModifiedUnixDateTime," + BLOB_LIST + " FROM %s.FullData WHERE DetailLevel=? AND PosX=? AND PosZ=?";
            try (PreparedStatement left = connection.prepareStatement(select.formatted("main")); PreparedStatement right = connection.prepareStatement(select.formatted("source")))
            {
                for (Key key : keys)
                {
                    byte[][][] blobs = new byte[2][BLOBS.length][];
                    int[] modes = new int[2];
                    long[] modified = new long[2];
                    for (int side = 0; side < 2; side++)
                    {
                        PreparedStatement p = side == 0 ? left : right;
                        p.setInt(1, key.detail);
                        p.setInt(2, key.x);
                        p.setInt(3, key.z);
                        try (ResultSet r = p.executeQuery())
                        {
                            if (!r.next()) throw new IOException("Row missing: " + key);
                            modes[side] = r.getInt(1);
                            modified[side] = r.getLong(2);
                            for (int i = 0; i < BLOBS.length; i++) blobs[side][i] = r.getBytes(3 + i);
                        }
                    }
                    if (modified[0] != modified[1]) throw new IOException("Times differ: " + key);
                    waiting.add(pool.submit(() -> compare.row(key, modified[0], blobs[0], modes[0], blobs[1], modes[1])));
                    if (waiting.size() >= threads * 8) rows.add(waiting.poll().get());
                }
                while (!waiting.isEmpty()) rows.add(waiting.poll().get());
            }
            rows.sort(Comparator.comparingLong(FarViewMarker.Row::key));
            return rows;
        }
    }

    /** XZ rows against the source, decoded both as DH reads them and as the mod's converter does. */
    static List<FarViewMarker.Row> verify(Path packed, Path source, ExecutorService pool, int threads, AtomicLong lz4Bytes) throws Exception
    {
        return compare(packed, source, pool, threads, (key, modified, xz, xzMode, original, mode) -> {
            if (xzMode != FarViewCodec.XZ) throw new IOException("Row is not XZ: " + key);
            for (int i = 0; i < BLOBS.length; i++)
            {
                if ((xz[i] == null) != (original[i] == null)) throw new IOException("Blob missing: " + key);
                if (xz[i] == null) continue;
                FarViewCodec.Bytes want = WORKER.get().decode(original[i], mode);
                byte[] got = new byte[want.size()];
                try (var in = new DataInputStream(new XZInputStream(new BufferedInputStream(new ByteArrayInputStream(xz[i])), ARRAYS.get())))
                {
                    in.readFully(got);
                }
                if (!Arrays.equals(got, 0, got.length, want.array(), 0, want.size())) throw new IOException("DH's reading differs: " + key + " " + BLOBS[i]);
            }
            long digest = WORKER.get().digest(original, mode);
            FarViewCodec.Converted back = SECOND.get().toLz4(xz);
            if (back.digest() != digest) throw new IOException("The converter's reading differs: " + key);
            for (byte[] blob : back.blobs()) if (blob != null) lz4Bytes.addAndGet(blob.length);
            return new FarViewMarker.Row(key.packed(), modified, digest);
        });
    }

    static void prove(Path folder, Path source, Path work, int processors) throws Exception
    {
        Files.createDirectories(work);
        Path database = work.resolve("DistantHorizons.sqlite"), marker = work.resolve(FarViewMarker.NAME);
        // A folder left by an interrupted run is continued, as the game would.
        if (!Files.exists(database))
        {
            Files.copy(folder.resolve("DistantHorizons.sqlite"), database);
            Files.copy(folder.resolve(FarViewMarker.NAME), marker);
        }
        var run = new FarViewUnpacker(List.of(marker), processors)
        {
            @Override protected void problem(Throwable problem)
            {
                problem.printStackTrace();
            }
        };
        long started = System.nanoTime();
        var thread = new Thread(() -> run.run(FarViewXz.class.getClassLoader()));
        thread.start();
        while (thread.isAlive())
        {
            thread.join(2000);
            System.out.printf("%5.1f%%  %d s left  %.0f s%n", run.progress() * 100, run.secondsLeft(), seconds(started));
        }
        long heap = ManagementFactory.getMemoryPoolMXBeans().stream().filter(p -> p.getType() == MemoryType.HEAP).mapToLong(p -> p.getPeakUsage().getUsed()).sum();
        System.out.printf("%s in %.1f s, %d rows converted, %d bytes, marker left %b, peak heap at most %d MB%n",
                run.state(), seconds(started), run.converted(), Files.size(database), Files.exists(marker), heap >> 20);
        if (run.state() != FarViewUnpacker.State.DONE) throw new IOException("Not converted: " + run.failure());
        int threads = Math.max(1, processors - 4);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        var identical = new AtomicInteger();
        int rows = compare(database, source, pool, threads, (key, modified, lz4, lz4Mode, original, mode) -> {
            if (lz4Mode != FarViewCodec.LZ4) throw new IOException("Row is not LZ4: " + key);
            if (Arrays.deepEquals(lz4, original)) identical.incrementAndGet();
            long digest = WORKER.get().digest(lz4, lz4Mode);
            for (int i = 0; i < BLOBS.length; i++)
            {
                if (lz4[i] == null ? original[i] != null : original[i] == null) throw new IOException("Blob missing: " + key);
                if (lz4[i] == null) continue;
                var got = WORKER.get().decode(lz4[i], lz4Mode);
                var want = SECOND.get().decode(original[i], mode);
                if (!Arrays.equals(got.array(), 0, got.size(), want.array(), 0, want.size())) throw new IOException("Round trip differs: " + key + " " + BLOBS[i]);
            }
            return new FarViewMarker.Row(key.packed(), modified, digest);
        }).size();
        pool.shutdown();
        System.out.println("round trip equal for all " + rows + " rows, " + identical.get() + " of them byte for byte");
    }

    static double seconds(long since)
    {
        return (System.nanoTime() - since) / 1e9;
    }

    static String sha256(Path file) throws Exception
    {
        var digest = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(file))
        {
            byte[] buffer = new byte[1 << 20];
            for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
