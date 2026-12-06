package dev.openfish.anticheat;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;

import java.util.List;

/** Records the arguments of each dispatch so a test can assert a punish ran. */
final class RecordingCommand extends Command {
    private final List<String> runs;

    RecordingCommand(String name, List<String> runs) {
        super(name);
        this.runs = runs;
    }

    @Override
    public boolean execute(CommandSender sender, String label, String[] args) {
        runs.add(String.join(" ", args));
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        return List.of();
    }
}
