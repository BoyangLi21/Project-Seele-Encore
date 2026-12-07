package com.projectseele.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Distant Horizons 2.3.4 finds the open part of a layer's side by going through every point of the neighbour column, empty
 * slots too, and walking each from its bottom to its top, though only the layer's own height is ever read. With the GeoFront
 * under the surface the columns are long: after a trip across the map its eight threads worked for more than a minute, and
 * until then the far view had holes and hills of 16-block cubes. SeeleCompatibilityPlugin.clipDhNeighbourWalkR66 keeps it to
 * the points and heights beside the layer; the faces come out the same.
 */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.ColumnBox", remap = false)
public abstract class DhMeshBuildR66Mixin
{
}
