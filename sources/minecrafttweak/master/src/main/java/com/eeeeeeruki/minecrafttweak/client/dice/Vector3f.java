//#file-if DICE_FX
package com.eeeeeeruki.minecrafttweak.client.dice;

/** ダイスの見た目で使う3次元ベクトル（JOML の Vector3f と同じ書き方。JOML がない古い版でも動くように自前で持つ）。 */
public final class Vector3f {
    public float x, y, z;

    public Vector3f() {
    }

    public Vector3f(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public Vector3f(Vector3f v) {
        this(v.x, v.y, v.z);
    }

    public Vector3f set(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
        return this;
    }

    public Vector3f set(Vector3f v) {
        return set(v.x, v.y, v.z);
    }

    public Vector3f add(Vector3f v) {
        x += v.x;
        y += v.y;
        z += v.z;
        return this;
    }

    public Vector3f sub(Vector3f v) {
        x -= v.x;
        y -= v.y;
        z -= v.z;
        return this;
    }

    public Vector3f mul(float s) {
        x *= s;
        y *= s;
        z *= s;
        return this;
    }

    public Vector3f div(float s) {
        return mul(1f / s);
    }

    public Vector3f negate() {
        return mul(-1f);
    }

    public float dot(Vector3f v) {
        return x * v.x + y * v.y + z * v.z;
    }

    public Vector3f cross(Vector3f v) {
        return set(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x);
    }

    public float lengthSquared() {
        return x * x + y * y + z * z;
    }

    public float length() {
        return (float) Math.sqrt(lengthSquared());
    }

    public Vector3f normalize() {
        float l = length();
        return l > 0 ? div(l) : this;
    }

    public float distanceSquared(Vector3f v) {
        float dx = x - v.x, dy = y - v.y, dz = z - v.z;
        return dx * dx + dy * dy + dz * dz;
    }

    public float distance(Vector3f v) {
        return (float) Math.sqrt(distanceSquared(v));
    }

    /** q で回したものを dest に入れて返す。 */
    public Vector3f rotate(Quaternionf q, Vector3f dest) {
        // v' = v + 2w(q×v) + 2(q×(q×v))
        float tx = 2 * (q.y * z - q.z * y), ty = 2 * (q.z * x - q.x * z), tz = 2 * (q.x * y - q.y * x);
        float nx = x + q.w * tx + (q.y * tz - q.z * ty);
        float ny = y + q.w * ty + (q.z * tx - q.x * tz);
        float nz = z + q.w * tz + (q.x * ty - q.y * tx);
        return dest.set(nx, ny, nz);
    }
}
