/**
 * Loader-agnostic core: link rules, pad modes, areas and statuses, ship pose math.
 * Must not import net.neoforged.* or appeng.* so it can be unit tested
 * and reused if a second loader is ever targeted. Minecraft's own value types (Vec3, AABB,
 * Direction, BlockPos) are fine: they need no running game. See PLAN.md.
 */
package io.github.myrddraall.mcsingularity.core;
