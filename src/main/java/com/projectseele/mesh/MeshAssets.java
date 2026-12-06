package com.projectseele.mesh;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Finds mesh JSON that a packed jar may hold only as its binary twin
 * ({@link MeshBinary#SUFFIX}). A JSON copy in any pack always wins, so a stale
 * binary never hides a newer JSON and a resource pack's JSON overrides the jar.
 * Client resource reads reach the twin through the resource manager mixin;
 * classpath reads go through {@link #classpathStream} and {@link #classpathPresent}.
 */
public final class MeshAssets
{
    /** A mesh JSON resource answered by its binary twin; reads as the exact source JSON bytes. */
    public static final class BinaryResource extends Resource
    {
        private final Resource binary;

        BinaryResource(Resource binary)
        {
            super(binary.source(), regenerated(binary));
            this.binary = binary;
        }

        public Resource binary()
        {
            return binary;
        }

        private static IoSupplier<InputStream> regenerated(Resource binary)
        {
            return () -> new ByteArrayInputStream(decode(binary.open()).json());
        }
    }

    /** The resource to load and whether it is the binary form. */
    public record Selection(Resource resource, boolean binary) {}

    /** Mesh JSON under assets/projectseele/mesh, as a resource path or a classpath path. */
    public static boolean isMeshJson(String path)
    {
        return path.endsWith(".json") && (path.startsWith("mesh/") || path.startsWith("/assets/projectseele/mesh/")
                || path.startsWith("assets/projectseele/mesh/"));
    }

    public static boolean isMeshJson(ResourceLocation location)
    {
        return location.getNamespace().equals("projectseele") && isMeshJson(location.getPath());
    }

    /** The binary twin of a mesh JSON resource, read as JSON; empty if there is none. */
    public static Optional<Resource> binaryTwin(ResourceManager manager, ResourceLocation location)
    {
        if (!isMeshJson(location)) return Optional.empty();
        return manager.getResource(new ResourceLocation(location.getNamespace(), MeshBinary.binaryPath(location.getPath())))
                .map(BinaryResource::new);
    }

    /** The JSON if any pack has it, else the binary twin to decode directly. */
    public static Optional<Selection> select(ResourceManager manager, ResourceLocation location)
    {
        Optional<Resource> found = manager.getResource(location);
        if (found.isEmpty()) found = binaryTwin(manager, location);
        return found.map(resource -> resource instanceof BinaryResource twin
                ? new Selection(twin.binary(), true) : new Selection(resource, false));
    }

    /** Drop-in for {@code anchor.getResourceAsStream(absolutePath)}: null when neither form exists. */
    public static InputStream classpathStream(Class<?> anchor, String absolutePath) throws IOException
    {
        InputStream json = anchor.getResourceAsStream(absolutePath);
        if (json != null || !isMeshJson(absolutePath)) return json;
        InputStream binary = anchor.getResourceAsStream(MeshBinary.binaryPath(absolutePath));
        return binary == null ? null : new ByteArrayInputStream(decode(binary).json());
    }

    /** Drop-in for {@code anchor.getResource(absolutePath) != null}. */
    public static boolean classpathPresent(Class<?> anchor, String absolutePath)
    {
        return anchor.getResource(absolutePath) != null
                || isMeshJson(absolutePath) && anchor.getResource(MeshBinary.binaryPath(absolutePath)) != null;
    }

    /** Reads and closes a binary mesh stream. */
    public static MeshBinary decode(InputStream binary) throws IOException
    {
        try (var input = new BufferedInputStream(binary, 1 << 16))
        {
            return MeshBinary.read(input);
        }
    }

    private MeshAssets() {}
}
