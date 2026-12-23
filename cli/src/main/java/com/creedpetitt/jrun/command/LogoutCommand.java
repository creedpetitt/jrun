package com.creedpetitt.jrun.command;

import com.creedpetitt.jrun.JRun;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.ParentCommand;

import java.io.IOException;
import java.util.concurrent.Callable;

/**
 * Deletes the locally stored JWT and server configuration.
 */
@Command(
        name = "logout",
        mixinStandardHelpOptions = true,
        description = "Delete locally stored credentials."
)
public class LogoutCommand implements Callable<Integer> {

    @ParentCommand
    JRun root;

    @Override
    public Integer call() throws IOException {
        boolean removed = root.credentialStore().delete();
        if (removed) {
            root.out().println("Logged out (removed " + root.credentialStore().filePath() + ").");
        } else {
            root.out().println("No stored credentials found.");
        }
        return ExitCode.OK;
    }
}
