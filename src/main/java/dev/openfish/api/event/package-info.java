/**
 * Cancellable events fired by the OpenFish API and its built-in fishing loop.
 *
 * <p>Handlers run synchronously on the server thread. Register them with the
 * normal Bukkit {@code PluginManager} after OpenFish is enabled. Every event is
 * documented with the exact rollback or veto behaviour of the calls that fire
 * it.</p>
 *
 * @since 1.0.0
 */
package dev.openfish.api.event;
