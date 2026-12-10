//#file-if DICE_FX
package com.eeeeeeruki.minecrafttweak.client.dice;

/** ダイスの見た目で使う回転（JOML の Quaternionf と同じ書き方）。 */
public final class Quaternionf {
    public float x, y, z, w = 1;

    public Quaternionf() {
    }

    public Quaternionf(float x, float y, float z, float w) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.w = w;
    }

    public Quaternionf(Quaternionf q) {
        this(q.x, q.y, q.z, q.w);
    }

    public Quaternionf set(Quaternionf q) {
        x = q.x;
        y = q.y;
        z = q.z;
        w = q.w;
        return this;
    }

    public Quaternionf set(float x, float y, float z, float w) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.w = w;
        return this;
    }

    public float dot(Quaternionf q) {
        return x * q.x + y * q.y + z * q.z + w * q.w;
    }

    public Quaternionf normalize() {
        float l = (float) Math.sqrt(dot(this));
        if (l > 0) {
            x /= l;
            y /= l;
            z /= l;
            w /= l;
        }
        return this;
    }

    /** this * q を dest に（q を先に回してから this）。 */
    public Quaternionf mul(Quaternionf q, Quaternionf dest) {
        float nx = w * q.x + x * q.w + y * q.z - z * q.y;
        float ny = w * q.y - x * q.z + y * q.w + z * q.x;
        float nz = w * q.z + x * q.y - y * q.x + z * q.w;
        float nw = w * q.w - x * q.x - y * q.y - z * q.z;
        return dest.set(nx, ny, nz, nw);
    }

    public Quaternionf mul(Quaternionf q) {
        return mul(q, this);
    }

    /** 軸 (ax, ay, az)（長さ1）のまわりに angle 回したもの（いまの回転は捨てる）。 */
    public Quaternionf rotationAxis(float angle, float ax, float ay, float az) {
        float s = (float) Math.sin(angle / 2);
        return set(ax * s, ay * s, az * s, (float) Math.cos(angle / 2));
    }

    /** this に、軸 (ax, ay, az) のまわりの回転をあとからかける（JOML の rotateAxis と同じ: this * R）。 */
    public Quaternionf rotateAxis(float angle, float ax, float ay, float az) {
        return mul(new Quaternionf().rotationAxis(angle, ax, ay, az), this);
    }

    public Quaternionf rotateXYZ(float ax, float ay, float az) {
        rotateAxis(ax, 1, 0, 0);
        rotateAxis(ay, 0, 1, 0);
        return rotateAxis(az, 0, 0, 1);
    }

    /** from の向きを to の向きに回す回転（いまの回転は捨てる）。 */
    public Quaternionf rotationTo(Vector3f from, Vector3f to) {
        Vector3f a = new Vector3f(from).normalize(), b = new Vector3f(to).normalize();
        float d = a.dot(b);
        if (d < -0.999999f) {
            Vector3f axis = new Vector3f(1, 0, 0).cross(a);
            if (axis.lengthSquared() < 1e-6f) {
                axis = new Vector3f(0, 1, 0).cross(a);
            }
            axis.normalize();
            return rotationAxis((float) Math.PI, axis.x, axis.y, axis.z);
        }
        Vector3f c = new Vector3f(a).cross(b);
        return set(c.x, c.y, c.z, 1 + d).normalize();
    }

    /** this から q へ t だけ進めたものを dest に。 */
    public Quaternionf slerp(Quaternionf q, float t, Quaternionf dest) {
        float cos = dot(q);
        float sign = cos < 0 ? -1 : 1;
        cos = Math.abs(cos);
        float a, b;
        if (cos > 0.9995f) {
            a = 1 - t;
            b = t;
        } else {
            float angle = (float) Math.acos(cos);
            float sin = (float) Math.sin(angle);
            a = (float) Math.sin((1 - t) * angle) / sin;
            b = (float) Math.sin(t * angle) / sin;
        }
        b *= sign;
        return dest.set(a * x + b * q.x, a * y + b * q.y, a * z + b * q.z, a * w + b * q.w).normalize();
    }

    public Quaternionf slerp(Quaternionf q, float t) {
        return slerp(q, t, this);
    }

    /** 3本の軸（列: c0, c1, c2。直交して長さ1）が作る回転。 */
    public static Quaternionf fromBasis(Vector3f c0, Vector3f c1, Vector3f c2) {
        float m00 = c0.x, m10 = c0.y, m20 = c0.z, m01 = c1.x, m11 = c1.y, m21 = c1.z, m02 = c2.x, m12 = c2.y, m22 = c2.z;
        float tr = m00 + m11 + m22;
        Quaternionf q = new Quaternionf();
        if (tr > 0) {
            float s = (float) Math.sqrt(tr + 1) * 2;
            q.set((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25f * s);
        } else if (m00 > m11 && m00 > m22) {
            float s = (float) Math.sqrt(1 + m00 - m11 - m22) * 2;
            q.set(0.25f * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s);
        } else if (m11 > m22) {
            float s = (float) Math.sqrt(1 + m11 - m00 - m22) * 2;
            q.set((m01 + m10) / s, 0.25f * s, (m12 + m21) / s, (m02 - m20) / s);
        } else {
            float s = (float) Math.sqrt(1 + m22 - m00 - m11) * 2;
            q.set((m02 + m20) / s, (m12 + m21) / s, 0.25f * s, (m10 - m01) / s);
        }
        return q.normalize();
    }
}
