package com.creedpetitt.jrun.command;

import com.creedpetitt.jrun.JRun;
import com.creedpetitt.jrun.client.ApiClient;
import com.creedpetitt.jrun.client.ApiModels.TokenResponse;
import com.creedpetitt.jrun.config.CredentialStore.Credentials;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParentCommand;

import java.io.Console;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Callable;

/**
 * Authenticates against {@code POST /auth/token} and stores the JWT locally.
 */
@Command(
        name = "login",
        mixinStandardHelpOptions = true,
        description = "Authenticate with the orchestrator and store credentials locally."
)
public class LoginCommand implements Callable<Integer> {

    static final String DEFAULT_SERVER_URL = "http://localhost:8080";

    @ParentCommand
    JRun root;

    @Option(names = {"-u", "--username"}, description = "Username to authenticate with.")
    String username;

    @Option(names = {"--password-stdin"}, description = "Read password from standard input.")
    boolean passwordStdin;

    private final Console console;
    private final InputStream stdin;

    public LoginCommand() {
        this(System.console(), System.in);
    }

    public LoginCommand(Console console, InputStream stdin) {
        this.console = console;
        this.stdin = stdin;
    }

    @Override
    public Integer call() throws IOException {
        PromptHelper prompts = new PromptHelper(console, stdin, root.out());

        String targetServer = resolveServerUrl(prompts);
        String targetUser = prompts.readRequired(username, "Username: ", "Username is required.");
        String password = prompts.readPassword("Password: ", passwordStdin);

        TokenResponse token = root.apiClient().login(targetServer, targetUser, password);
        root.credentialStore().save(new Credentials(targetServer, token.accessToken()));

        if (root.jsonOutput()) {
            root.printJson(token);
        } else {
            root.out().printf("Logged in to %s (credentials saved to %s)%n",
                    targetServer, root.credentialStore().filePath());
        }
        return ExitCode.OK;
    }

    private String resolveServerUrl(PromptHelper prompts) throws IOException {
        String server = root.serverUrl();
        if (server == null || server.isBlank()) {
            String fallback = root.credentialStore().load()
                    .map(Credentials::serverUrl)
                    .filter(s -> s != null && !s.isBlank())
                    .orElse(DEFAULT_SERVER_URL);

            if (passwordStdin) {
                server = fallback;
            } else {
                String entered = prompts.readLine("Server URL [" + fallback + "]: ");
                server = (entered == null || entered.isBlank()) ? fallback : entered.trim();
            }
        }
        return ApiClient.normalizeBaseUrl(server);
    }
}
