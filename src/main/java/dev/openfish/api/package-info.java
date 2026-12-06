/**
 * Public integration API for OpenFish.
 *
 * <p>Start with {@link dev.openfish.api.OpenFishApi}. Obtain it from
 * {@code OpenFishPlugin#api()} after OpenFish has enabled, and call it from the
 * server thread. The interfaces, records and events in this package are the
 * supported surface for other plugins; everything in {@code dev.openfish.rod}
 * and the other internal packages is implementation detail and may change
 * between releases.</p>
 *
 * <p>See the bundled {@code API.md} and the project website for guides and
 * examples.</p>
 *
 * @since 1.0.0
 */
package dev.openfish.api;
