package dev.thorium.world;

import org.joml.Matrix4f;

/** A view with its picture's edges, and whether what caves hide is left out. */
record Look(View view, Matrix4f viewProjection, boolean caveCulling) {}
