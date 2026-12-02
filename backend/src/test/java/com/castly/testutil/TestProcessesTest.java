package com.castly.testutil;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class TestProcessesTest {
  public static class Child {
    public static void main(String[] args) {
      System.out.println("fixture stdout preserved");
      System.err.println("fixture stderr preserved");
      System.exit(7);
    }
  }

  @Test
  void preservesBothDiagnosticStreamsAndFailureStatus(CapturedOutput output) throws Exception {
    String executable = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
    int status = TestProcesses.run(new ProcessBuilder(
        Path.of(System.getProperty("java.home"), "bin", executable).toString(),
        "-cp", System.getProperty("java.class.path"), Child.class.getName()));
    assertEquals(7, status);
    assertTrue(output.getOut().contains("fixture stdout preserved"));
    assertTrue(output.getOut().contains("fixture stderr preserved"));
  }
}
