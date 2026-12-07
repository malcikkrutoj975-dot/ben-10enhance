package com.ben10mod.fx;

import com.ben10mod.network.FxPayload;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

/** Server-side effect helpers: coloured lightning, rings, bursts and screen effects for nearby players. */
public final class Fx {
    private Fx() {
    }

    public static int colorInt(float[] c) {
        return ((int) (c[0] * 255) << 16) | ((int) (c[1] * 255) << 8) | (int) (c[2] * 255);
    }

    public static DustParticleEffect dust(float[] c, float size) {
        return new DustParticleEffect(new Vector3f(c[0], c[1], c[2]), size);
    }

    public static void dustAt(ServerWorld w, Vec3d p, float[] c, float size) {
        w.spawnParticles(dust(c, size), p.x, p.y, p.z, 1, 0, 0, 0, 0);
    }

    /** Random coloured sparks inside a ball. */
    public static void burst(ServerWorld w, Vec3d center, float[] c, int count, double radius) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            Vec3d d = new Vec3d(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize()
                    .multiply(radius * r.nextDouble());
            dustAt(w, center.add(d), c, 0.8f + r.nextFloat() * 0.8f);
        }
    }

    /** A jagged lightning bolt between two points. */
    public static void arc(ServerWorld w, Vec3d a, Vec3d b, float[] c, double jitter) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int segments = Math.max(3, (int) (a.distanceTo(b) * 1.5));
        Vec3d prev = a;
        for (int i = 1; i <= segments; i++) {
            double t = i / (double) segments;
            Vec3d p = a.lerp(b, t);
            if (i < segments) {
                p = p.add((r.nextDouble() - 0.5) * jitter, (r.nextDouble() - 0.5) * jitter,
                        (r.nextDouble() - 0.5) * jitter);
            }
            int steps = Math.max(1, (int) (prev.distanceTo(p) / 0.2));
            for (int s = 0; s <= steps; s++) {
                dustAt(w, prev.lerp(p, s / (double) steps), c, 0.7f);
            }
            prev = p;
        }
    }

    /** Several bolts flying out of one point (the "purple lightning burst" look). */
    public static void lightningBurst(ServerWorld w, Vec3d center, float[] c, int arcs, double radius) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < arcs; i++) {
            Vec3d d = new Vec3d(r.nextGaussian(), r.nextGaussian() * 0.6, r.nextGaussian()).normalize()
                    .multiply(radius * (0.6 + r.nextDouble() * 0.4));
            arc(w, center, center.add(d), c, 0.5);
        }
        burst(w, center, c, 25, radius * 0.5);
    }

    /** A horizontal ring of coloured dust. */
    public static void ring(ServerWorld w, Vec3d center, double radius, float[] c, int points, float size) {
        for (int i = 0; i < points; i++) {
            double ang = Math.PI * 2 * i / points;
            dustAt(w, center.add(Math.cos(ang) * radius, 0, Math.sin(ang) * radius), c, size);
        }
    }

    /** Sends a screen effect ("flash", "shake_s/m/l", "veins", "timestop", "timestop_end") to players nearby. */
    public static void broadcast(ServerWorld w, Vec3d pos, String id, int param, double range) {
        FxPayload payload = new FxPayload(id, pos.x, pos.y, pos.z, param);
        for (ServerPlayerEntity p : PlayerLookup.around(w, pos, range)) {
            ServerPlayNetworking.send(p, payload);
        }
    }
}
