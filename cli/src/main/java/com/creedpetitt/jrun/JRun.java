package com.creedpetitt.jrun;

import com.creedpetitt.jrun.client.ApiClient;
import com.creedpetitt.jrun.command.LoginCommand;
import com.creedpetitt.jrun.command.LogoutCommand;
import com.creedpetitt.jrun.command.RunCommand;
import com.creedpetitt.jrun.command.UserCommand;
import com.creedpetitt.jrun.command.WorkflowCommand;
import com.creedpetitt.jrun.config.CredentialStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

import java.io.PrintWriter;
import java.util.concurrent.Callable;

/**
 * Root Picocli entrypoint for the {@code jrun} CLI.
 */
@Command(
        name = "jrun",
        mixinStandardHelpOptions = true,
        version = "jrun 0.1.0",
        description = "CLI for the workflow orchestrator.",
        subcommands = {
                LoginCommand.class,
                LogoutCommand.class,
                UserCommand.class,
                WorkflowCommand.class,
                RunCommand.class
        }
)
public class JRun implements Callable<Integer> {

    private static final ObjectMapper PRETTY_MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    private final CredentialStore credentialStore;
    private final ApiClient apiClient;

    @Spec
    CommandSpec spec;

    @Option(
            names = {"--server"},
            description = "Override the orchestrator server base URL.",
            scope = CommandLine.ScopeType.INHERIT
    )
    String serverUrl;

    @Option(
            names = {"--json"},
            description = "Output raw JSON responses.",
            scope = CommandLine.ScopeType.INHERIT
    )
    boolean jsonOutput;

    public JRun() {
        this.credentialStore = new CredentialStore();
        this.apiClient = new ApiClient(this.credentialStore);
    }

    public JRun(CredentialStore credentialStore, ApiClient apiClient) {
        this.credentialStore = credentialStore;
        this.apiClient = apiClient;
    }

    public CredentialStore credentialStore() {
        return credentialStore;
    }

    public ApiClient apiClient() {
        return apiClient;
    }

    public String serverUrl() {
        return serverUrl;
    }

    public boolean jsonOutput() {
        return jsonOutput;
    }

    public PrintWriter out() {
        return spec.commandLine().getOut();
    }

    public PrintWriter err() {
        return spec.commandLine().getErr();
    }

    public void printJson(Object value) throws JsonProcessingException {
        out().println(PRETTY_MAPPER.writeValueAsString(value));
    }

    @Override
    public Integer call() {
        spec.commandLine().usage(out());
        return CommandLine.ExitCode.OK;
    }

    public static CommandLine createCommandLine(JRun root) {
        CommandLine cmd = new CommandLine(root);
        cmd.setExecutionExceptionHandler((ex, commandLine, parseResult) -> {
            String message = ex.getMessage();
            commandLine.getErr().println(
                    (message == null || message.isBlank()) ? ex.getClass().getSimpleName() : message);
            return CommandLine.ExitCode.SOFTWARE;
        });
        return cmd;
    }

    public static void main(String[] args) {
        int exitCode = createCommandLine(new JRun()).execute(args);
        System.exit(exitCode);
    }
}
