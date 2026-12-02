package com.castly.testutil;

import java.io.IOException;

/** Route child diagnostics through Java's captured stream, never Surefire's native protocol FD. */
public final class TestProcesses {
  private TestProcesses() {}

  public static int run(ProcessBuilder command) throws IOException, InterruptedException {
    Process child = command.redirectErrorStream(true).start();
    try (var output = child.getInputStream()) {
      output.transferTo(System.out);
    }
    return child.waitFor();
  }
}
