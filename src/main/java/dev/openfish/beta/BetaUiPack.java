package dev.openfish.beta;

import java.nio.file.Path;

public record BetaUiPack(Path file, byte[] bytes, byte[] sha1, long builtAt) {
}
