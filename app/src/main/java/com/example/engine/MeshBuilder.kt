package com.example.engine

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class MeshBounds(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
    val minZ: Float,
    val maxZ: Float,
)

/**
 * Interleaved vertex buffer builder:
 * [x, y, z, nx, ny, nz, r, g, b, matType, u, v] = 12 floats (48 bytes) per vertex.
 */
class MeshBuilder(initialVertices: Int = 4096) {
    companion object {
        const val FLOATS_PER_VERTEX = 12
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4

        const val MAT_MATTE = 0f
        const val MAT_PAINT = 1f
        const val MAT_CHROME = 2f
        const val MAT_GLASS = 3f
        const val MAT_HEADLIGHT = 4f
        const val MAT_TAILLIGHT = 5f
        const val MAT_INTERIOR = 6f
        const val MAT_GAUGE_SCREEN = 7f
        const val MAT_NIGHT_WINDOW = 14f
        const val MAT_NIGHT_HALO = 15f
    }

    private var data = FloatArray(initialVertices * FLOATS_PER_VERTEX)
    var vertexCount: Int = 0
        private set

    private var minX = Float.POSITIVE_INFINITY
    private var maxX = Float.NEGATIVE_INFINITY
    private var minY = Float.POSITIVE_INFINITY
    private var maxY = Float.NEGATIVE_INFINITY
    private var minZ = Float.POSITIVE_INFINITY
    private var maxZ = Float.NEGATIVE_INFINITY

    private fun ensureCapacity(additionalVertices: Int) {
        val needed = (vertexCount + additionalVertices) * FLOATS_PER_VERTEX
        if (needed > data.size) {
            var newSize = data.size * 2
            while (newSize < needed) newSize *= 2
            data = data.copyOf(newSize)
        }
    }

    fun addVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_MATTE,
        u: Float = 0f, v: Float = 0f,
    ) {
        ensureCapacity(1)
        val o = vertexCount * FLOATS_PER_VERTEX
        data[o] = x; data[o + 1] = y; data[o + 2] = z
        data[o + 3] = nx; data[o + 4] = ny; data[o + 5] = nz
        data[o + 6] = r; data[o + 7] = g; data[o + 8] = b
        data[o + 9] = mat
        data[o + 10] = u; data[o + 11] = v
        vertexCount++

        if (x < minX) minX = x
        if (x > maxX) maxX = x
        if (y < minY) minY = y
        if (y > maxY) maxY = y
        if (z < minZ) minZ = z
        if (z > maxZ) maxZ = z
    }

    fun addTri(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_MATTE,
    ) {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-6f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        addVertex(x0, y0, z0, nx, ny, nz, r, g, b, mat)
        addVertex(x1, y1, z1, nx, ny, nz, r, g, b, mat)
        addVertex(x2, y2, z2, nx, ny, nz, r, g, b, mat)
    }

    fun addQuad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_MATTE,
    ) {
        addTri(x0, y0, z0, x1, y1, z1, x2, y2, z2, r, g, b, mat)
        addTri(x0, y0, z0, x2, y2, z2, x3, y3, z3, r, g, b, mat)
    }

    fun addSmoothQuad(
        p0: FloatArray, n0: FloatArray,
        p1: FloatArray, n1: FloatArray,
        p2: FloatArray, n2: FloatArray,
        p3: FloatArray, n3: FloatArray,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_MATTE,
    ) {
        addVertex(p0[0], p0[1], p0[2], n0[0], n0[1], n0[2], r, g, b, mat)
        addVertex(p1[0], p1[1], p1[2], n1[0], n1[1], n1[2], r, g, b, mat)
        addVertex(p2[0], p2[1], p2[2], n2[0], n2[1], n2[2], r, g, b, mat)
        addVertex(p0[0], p0[1], p0[2], n0[0], n0[1], n0[2], r, g, b, mat)
        addVertex(p2[0], p2[1], p2[2], n2[0], n2[1], n2[2], r, g, b, mat)
        addVertex(p3[0], p3[1], p3[2], n3[0], n3[1], n3[2], r, g, b, mat)
    }

    fun addTexturedQuad(
        x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
        nx: Float, ny: Float, nz: Float,
        mat: Float = MAT_GAUGE_SCREEN,
    ) {
        addVertex(x0, y0, z0, nx, ny, nz, 1f, 1f, 1f, mat, u0, v0)
        addVertex(x1, y1, z1, nx, ny, nz, 1f, 1f, 1f, mat, u1, v1)
        addVertex(x2, y2, z2, nx, ny, nz, 1f, 1f, 1f, mat, u2, v2)
        addVertex(x0, y0, z0, nx, ny, nz, 1f, 1f, 1f, mat, u0, v0)
        addVertex(x2, y2, z2, nx, ny, nz, 1f, 1f, 1f, mat, u2, v2)
        addVertex(x3, y3, z3, nx, ny, nz, 1f, 1f, 1f, mat, u3, v3)
    }

    fun addBoxMinMax(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_MATTE,
    ) {
        val loX = min(x0, x1); val hiX = max(x0, x1)
        val loY = min(y0, y1); val hiY = max(y0, y1)
        val loZ = min(z0, z1); val hiZ = max(z0, z1)
        // Front (+Z)
        addQuad(loX, loY, hiZ, hiX, loY, hiZ, hiX, hiY, hiZ, loX, hiY, hiZ, r, g, b, mat)
        // Back (-Z)
        addQuad(hiX, loY, loZ, loX, loY, loZ, loX, hiY, loZ, hiX, hiY, loZ, r, g, b, mat)
        // Right (+X)
        addQuad(hiX, loY, hiZ, hiX, loY, loZ, hiX, hiY, loZ, hiX, hiY, hiZ, r, g, b, mat)
        // Left (-X)
        addQuad(loX, loY, loZ, loX, loY, hiZ, loX, hiY, hiZ, loX, hiY, loZ, r, g, b, mat)
        // Top (+Y)
        addQuad(loX, hiY, hiZ, hiX, hiY, hiZ, hiX, hiY, loZ, loX, hiY, loZ, r, g, b, mat)
        // Bottom (-Y)
        addQuad(loX, loY, loZ, hiX, loY, loZ, hiX, loY, hiZ, loX, loY, hiZ, r, g, b, mat)
    }

    fun addCylinderY(
        cx: Float, y0: Float, y1: Float, cz: Float,
        rBottom: Float, rTop: Float, segments: Int,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_MATTE,
        capTop: Boolean = true,
    ) {
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val p0 = floatArrayOf(cx + c0 * rBottom, y0, cz + s0 * rBottom)
            val p1 = floatArrayOf(cx + c1 * rBottom, y0, cz + s1 * rBottom)
            val p2 = floatArrayOf(cx + c1 * rTop, y1, cz + s1 * rTop)
            val p3 = floatArrayOf(cx + c0 * rTop, y1, cz + s0 * rTop)
            val n0 = floatArrayOf(c0, 0f, s0)
            val n1 = floatArrayOf(c1, 0f, s1)
            addSmoothQuad(p0, n0, p1, n1, p2, n1, p3, n0, r, g, b, mat)
            if (capTop) {
                addTri(cx, y1, cz, p3[0], p3[1], p3[2], p2[0], p2[1], p2[2], r, g, b, mat)
            }
        }
    }

    /**
     * Cylinder oriented along X-axis (ideal for wheels, brake discs, axles, and round headlamps along Z).
     */
    fun addCylinderX(
        x0: Float, x1: Float, cy: Float, cz: Float,
        radius: Float, segments: Int,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_MATTE,
        capSides: Boolean = true,
    ) {
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val p0 = floatArrayOf(x0, cy + c0 * radius, cz + s0 * radius)
            val p1 = floatArrayOf(x1, cy + c0 * radius, cz + s0 * radius)
            val p2 = floatArrayOf(x1, cy + c1 * radius, cz + s1 * radius)
            val p3 = floatArrayOf(x0, cy + c1 * radius, cz + s1 * radius)
            val n0 = floatArrayOf(0f, c0, s0)
            val n1 = floatArrayOf(0f, c1, s1)
            addSmoothQuad(p0, n0, p1, n0, p2, n1, p3, n1, r, g, b, mat)
            if (capSides) {
                addTri(x1, cy, cz, p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], r, g, b, mat)
                addTri(x0, cy, cz, p3[0], p3[1], p3[2], p0[0], p0[1], p0[2], r, g, b, mat)
            }
        }
    }

    fun addCylinderZ(
        cx: Float, cy: Float, z0: Float, z1: Float,
        radius: Float, segments: Int,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_MATTE,
        capFront: Boolean = true,
    ) {
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val p0 = floatArrayOf(cx + c0 * radius, cy + s0 * radius, z0)
            val p1 = floatArrayOf(cx + c1 * radius, cy + s1 * radius, z0)
            val p2 = floatArrayOf(cx + c1 * radius, cy + s1 * radius, z1)
            val p3 = floatArrayOf(cx + c0 * radius, cy + s0 * radius, z1)
            val n0 = floatArrayOf(c0, s0, 0f)
            val n1 = floatArrayOf(c1, s1, 0f)
            addSmoothQuad(p0, n0, p1, n1, p2, n1, p3, n0, r, g, b, mat)
            if (capFront) {
                addTri(cx, cy, z1, p3[0], p3[1], p3[2], p2[0], p2[1], p2[2], r, g, b, mat)
                addTri(cx, cy, z0, p1[0], p1[1], p1[2], p0[0], p0[1], p0[2], r, g, b, mat)
            }
        }
    }

    /**
     * Torus oriented in the XY plane (for realistic steering wheels, spare tire rings, and round headlamp bezels).
     */
    fun addTorusXY(
        cx: Float, cy: Float, cz: Float,
        majorR: Float, minorR: Float,
        majorSegs: Int, minorSegs: Int,
        r: Float, g: Float, b: Float,
        mat: Float = MAT_INTERIOR,
    ) {
        val dU = (2.0 * PI / majorSegs).toFloat()
        val dV = (2.0 * PI / minorSegs).toFloat()
        for (i in 0 until majorSegs) {
            val u0 = i * dU
            val u1 = (i + 1) * dU
            val cu0 = cos(u0); val su0 = sin(u0)
            val cu1 = cos(u1); val su1 = sin(u1)
            for (j in 0 until minorSegs) {
                val v0 = j * dV
                val v1 = (j + 1) * dV
                val cv0 = cos(v0); val sv0 = sin(v0)
                val cv1 = cos(v1); val sv1 = sin(v1)

                fun pt(cu: Float, su: Float, cv: Float, sv: Float): FloatArray {
                    val rr = majorR + minorR * cv
                    return floatArrayOf(cx + rr * cu, cy + rr * su, cz + minorR * sv)
                }

                fun nrm(cu: Float, su: Float, cv: Float, sv: Float): FloatArray {
                    return floatArrayOf(cu * cv, su * cv, sv)
                }

                addSmoothQuad(
                    pt(cu0, su0, cv0, sv0), nrm(cu0, su0, cv0, sv0),
                    pt(cu1, su1, cv0, sv0), nrm(cu1, su1, cv0, sv0),
                    pt(cu1, su1, cv1, sv1), nrm(cu1, su1, cv1, sv1),
                    pt(cu0, su0, cv1, sv1), nrm(cu0, su0, cv1, sv1),
                    r, g, b, mat,
                )
            }
        }
    }

    fun bounds(): MeshBounds = if (vertexCount == 0) {
        MeshBounds(0f, 0f, 0f, 0f, 0f, 0f)
    } else {
        MeshBounds(minX, maxX, minY, maxY, minZ, maxZ)
    }

    fun toFloatArray(): FloatArray = data.copyOf(vertexCount * FLOATS_PER_VERTEX)

    fun uploadToGpu(): GpuMesh {
        val vboIds = IntArray(1)
        val vaoIds = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoIds, 0)
        GLES30.glGenBuffers(1, vboIds, 0)

        val vao = vaoIds[0]
        val vbo = vboIds[0]
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)

        val floatCount = vertexCount * FLOATS_PER_VERTEX
        val bb = ByteBuffer.allocateDirect(floatCount * 4).order(ByteOrder.nativeOrder())
        bb.asFloatBuffer().put(data, 0, floatCount)
        bb.position(0)

        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, floatCount * 4, bb, GLES30.GL_STATIC_DRAW)

        // location 0: aPos (vec3)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 0)
        // location 1: aNormal (vec3)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 12)
        // location 2: aColor (vec3)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 24)
        // location 3: aMat (float)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, STRIDE_BYTES, 36)
        // location 4: aUv (vec2)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 2, GLES30.GL_FLOAT, false, STRIDE_BYTES, 40)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return GpuMesh(vao, vbo, vertexCount)
    }
}

class GpuMesh(val vao: Int, val vbo: Int, val vertexCount: Int) {
    fun draw() {
        if (vertexCount <= 0 || vao == 0) return
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        if (vao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        if (vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
    }
}
