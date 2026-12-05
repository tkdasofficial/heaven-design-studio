package com.example.engine3d

import kotlin.math.*

data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }
}

// Double-precision vector for large-world coordinates and origin rebasing
data class Vec3d(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3d) = Vec3d(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3d) = Vec3d(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = Vec3d(x * s, y * s, z * s)
    fun dot(o: Vec3d): Double = x * o.x + y * o.y + z * o.z
    fun lengthSquared(): Double = x * x + y * y + z * z
    fun length(): Double = sqrt(lengthSquared())
    fun toVec3(): Vec3 = Vec3(x.toFloat(), y.toFloat(), z.toFloat())
}

// 6 clip-space frustum planes (ax + by + cz + d >= 0 means inside)
data class FrustumPlane(val a: Float, val b: Float, val c: Float, val d: Float) {
    fun distanceToPoint(x: Float, y: Float, z: Float): Float = a * x + b * y + c * z + d
}

data class FrustumPlanes(val planes: List<FrustumPlane>) {
    fun intersectsSphere(cx: Float, cy: Float, cz: Float, radius: Float): Boolean {
        for (p in planes) {
            if (p.distanceToPoint(cx, cy, cz) < -radius) return false
        }
        return true
    }
}

object Math3D {

    fun identity(): FloatArray = FloatArray(16).apply {
        this[0] = 1f; this[5] = 1f; this[10] = 1f; this[15] = 1f
    }

    fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(16)
        for (col in 0..3) {
            for (row in 0..3) {
                var sum = 0f
                for (k in 0..3) {
                    sum += a[k * 4 + row] * b[col * 4 + k]
                }
                out[col * 4 + row] = sum
            }
        }
        return out
    }

    fun perspective(fovDeg: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val safeNear = near.coerceAtLeast(0.01f)
        val safeFar = far.coerceAtLeast(safeNear + 10f)
        val out = FloatArray(16)
        val f = 1f / tan(Math.toRadians(fovDeg.toDouble()) / 2.0).toFloat()
        out[0] = f / aspect.coerceAtLeast(0.1f)
        out[5] = f
        out[10] = (safeFar + safeNear) / (safeNear - safeFar)
        out[11] = -1f
        out[14] = (2f * safeFar * safeNear) / (safeNear - safeFar)
        return out
    }

    fun ortho(halfW: Float, halfH: Float, near: Float, far: Float): FloatArray {
        val out = FloatArray(16)
        out[0] = 1f / halfW.coerceAtLeast(0.01f)
        out[5] = 1f / halfH.coerceAtLeast(0.01f)
        out[10] = -2f / (far - near)
        out[14] = -(far + near) / (far - near)
        out[15] = 1f
        return out
    }

    fun lookAt(eye: Vec3, center: Vec3, up: Vec3): FloatArray {
        val f = (center - eye).normalized()
        val s = f.cross(up).normalized()
        val u = s.cross(f)
        val out = identity()
        out[0] = s.x; out[4] = s.y; out[8] = s.z
        out[1] = u.x; out[5] = u.y; out[9] = u.z
        out[2] = -f.x; out[6] = -f.y; out[10] = -f.z
        out[12] = -s.dot(eye)
        out[13] = -u.dot(eye)
        out[14] = f.dot(eye)
        return out
    }

    // Dynamic near/far planes prevent depth-buffer z-fighting at close range AND clipping at multi-km range
    fun computeDynamicNearFar(cameraDistance: Double, maxRenderDistance: Double): Pair<Float, Float> {
        val near = (cameraDistance * 0.002).coerceIn(0.05, 50.0).toFloat()
        val far = maxOf(maxRenderDistance, cameraDistance * 6.0, 2500.0).coerceAtMost(2_000_000.0).toFloat()
        return near to far
    }

    fun trsMatrix(
        tx: Float, ty: Float, tz: Float,
        rxDeg: Float, ryDeg: Float, rzDeg: Float,
        sx: Float, sy: Float, sz: Float
    ): FloatArray {
        val rx = Math.toRadians(rxDeg.toDouble()).toFloat()
        val ry = Math.toRadians(ryDeg.toDouble()).toFloat()
        val rz = Math.toRadians(rzDeg.toDouble()).toFloat()

        val cx = cos(rx); val sxr = sin(rx)
        val cy = cos(ry); val syr = sin(ry)
        val cz = cos(rz); val szr = sin(rz)

        // Rz * Ry * Rx * Scale
        val r00 = cy * cz
        val r01 = cz * sxr * syr - cx * szr
        val r02 = cx * cz * syr + sxr * szr

        val r10 = cy * szr
        val r11 = cx * cz + sxr * syr * szr
        val r12 = cx * syr * szr - cz * sxr

        val r20 = -syr
        val r21 = cy * sxr
        val r22 = cx * cy

        return floatArrayOf(
            r00 * sx, r10 * sx, r20 * sx, 0f,
            r01 * sy, r11 * sy, r21 * sy, 0f,
            r02 * sz, r12 * sz, r22 * sz, 0f,
            tx, ty, tz, 1f
        )
    }

    // Subtracts Double worldOrigin BEFORE narrowing to 32-bit Float matrix for GPU precision
    fun trsMatrixRelative(
        worldX: Double, worldY: Double, worldZ: Double,
        origin: Vec3d,
        rxDeg: Float, ryDeg: Float, rzDeg: Float,
        sx: Double, sy: Double, sz: Double
    ): FloatArray {
        val rx = (worldX - origin.x).toFloat()
        val ry = (worldY - origin.y).toFloat()
        val rz = (worldZ - origin.z).toFloat()
        return trsMatrix(rx, ry, rz, rxDeg, ryDeg, rzDeg, sx.toFloat(), sy.toFloat(), sz.toFloat())
    }

    fun cameraEye(
        targetX: Float, targetY: Float, targetZ: Float,
        yawDeg: Float, pitchDeg: Float, distance: Float
    ): Vec3 {
        val yaw = Math.toRadians(yawDeg.toDouble()).toFloat()
        val pitch = Math.toRadians(pitchDeg.coerceIn(-85f, 85f).toDouble()).toFloat()
        val cosP = cos(pitch)
        val x = targetX + distance * cosP * sin(yaw)
        val y = targetY + distance * sin(pitch)
        val z = targetZ + distance * cosP * cos(yaw)
        return Vec3(x, y, z)
    }

    fun cameraEyeD(
        targetX: Double, targetY: Double, targetZ: Double,
        yawDeg: Float, pitchDeg: Float, distance: Double
    ): Vec3d {
        val yaw = Math.toRadians(yawDeg.toDouble())
        val pitch = Math.toRadians(pitchDeg.coerceIn(-85f, 85f).toDouble())
        val cosP = cos(pitch)
        val x = targetX + distance * cosP * sin(yaw)
        val y = targetY + distance * sin(pitch)
        val z = targetZ + distance * cosP * cos(yaw)
        return Vec3d(x, y, z)
    }

    // Gribb-Hartmann frustum plane extraction from column-major VP matrix
    fun extractFrustumPlanes(vp: FloatArray): FrustumPlanes {
        fun row(r: Int) = floatArrayOf(vp[r], vp[4 + r], vp[8 + r], vp[12 + r])
        fun normalizePlane(a: Float, b: Float, c: Float, d: Float): FrustumPlane {
            val len = sqrt(a * a + b * b + c * c).coerceAtLeast(1e-6f)
            return FrustumPlane(a / len, b / len, c / len, d / len)
        }
        val r0 = row(0)
        val r1 = row(1)
        val r2 = row(2)
        val r3 = row(3)
        return FrustumPlanes(
            listOf(
                normalizePlane(r3[0] + r0[0], r3[1] + r0[1], r3[2] + r0[2], r3[3] + r0[3]), // Left
                normalizePlane(r3[0] - r0[0], r3[1] - r0[1], r3[2] - r0[2], r3[3] - r0[3]), // Right
                normalizePlane(r3[0] + r1[0], r3[1] + r1[1], r3[2] + r1[2], r3[3] + r1[3]), // Bottom
                normalizePlane(r3[0] - r1[0], r3[1] - r1[1], r3[2] - r1[2], r3[3] - r1[3]), // Top
                normalizePlane(r3[0] + r2[0], r3[1] + r2[1], r3[2] + r2[2], r3[3] + r2[3]), // Near
                normalizePlane(r3[0] - r2[0], r3[1] - r2[1], r3[2] - r2[2], r3[3] - r2[3])  // Far
            )
        )
    }

    fun projectPoint(point: Vec3, mvp: FloatArray, viewW: Float, viewH: Float): Pair<Float, Float>? {
        val cx = mvp[0] * point.x + mvp[4] * point.y + mvp[8] * point.z + mvp[12]
        val cy = mvp[1] * point.x + mvp[5] * point.y + mvp[9] * point.z + mvp[13]
        val cw = mvp[3] * point.x + mvp[7] * point.y + mvp[11] * point.z + mvp[15]
        if (cw <= 0.001f) return null
        val ndcX = cx / cw
        val ndcY = cy / cw
        val sx = (ndcX * 0.5f + 0.5f) * viewW
        val sy = (0.5f - ndcY * 0.5f) * viewH
        return sx to sy
    }

    fun distancePointToRay(point: Vec3, rayOrigin: Vec3, rayDir: Vec3): Float {
        val toPoint = point - rayOrigin
        val proj = toPoint.dot(rayDir).coerceAtLeast(0f)
        val closest = rayOrigin + rayDir * proj
        return (point - closest).length()
    }
}
