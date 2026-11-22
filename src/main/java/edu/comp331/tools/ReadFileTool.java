package edu.comp331.tools;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

public class ReadFileTool implements AgentTool<String, String> {

    private static final int MAX_UTF16_CODE_UNITS = 10_000;
    private static final String TRUNCATION_NOTICE
            = "\n[truncated: file exceeds 10,000 characters]";

    private final SandboxFiles files;

    public ReadFileTool(SandboxFiles files) {
        this.files = files;
    }

    @Override
    public String name() {
        return "read_file";
    }

    @Override
    public String description() {
        return "Reads up to 10,000 UTF-16 code units from a file in the sandbox.";
    }

    @Override
    public String execute(String relativePath) throws ToolException {
        if (relativePath == null || relativePath.isBlank()) {
            throw new ToolException("A relative file path is required.");
        }

        try {
            Path requested = Path.of(relativePath);
            if (requested.isAbsolute()) {
                throw new ToolException("The path must be relative to the sandbox.");
            }

            String content = files.read(requested, MAX_UTF16_CODE_UNITS + 1);
            if (content.length() <= MAX_UTF16_CODE_UNITS) {
                return content;
            }

            int contentLimit = MAX_UTF16_CODE_UNITS - TRUNCATION_NOTICE.length();
            if (contentLimit > 0
                    && Character.isHighSurrogate(content.charAt(contentLimit - 1))
                    && Character.isLowSurrogate(content.charAt(contentLimit))) {
                contentLimit--;
            }
            return content.substring(0, contentLimit) + TRUNCATION_NOTICE;
        } catch (IOException | InvalidPathException e) {
            throw new ToolException("Could not read the requested file.", e);
        }
    }
}
