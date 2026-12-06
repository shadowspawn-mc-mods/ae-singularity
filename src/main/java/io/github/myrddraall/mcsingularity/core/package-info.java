/**
 * Loader-agnostic core: pad registry, link resolution, pose math.
 * Must not import net.neoforged.* or appeng.* so it can be unit tested
 * and reused if a second loader is ever targeted. See PLAN.md.
 */
package io.github.myrddraall.mcsingularity.core;
