/**
 * Cancellable events fired by the OpenFish API and its built-in fishing loop.
 *
 * <p>Handlers run synchronously on the server thread. Register them with the
 * normal Bukkit {@code PluginManager} after OpenFish is enabled. Both events are
 * documented with the exact rollback behaviour of each API call that fires
 * them.</p>
 *
 * @since 1.0.0
 */
package dev.openfish.api.event;
