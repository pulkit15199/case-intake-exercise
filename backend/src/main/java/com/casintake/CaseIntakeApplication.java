package com.casintake;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.Arrays;
import java.util.List;

@SpringBootApplication
public class CaseIntakeApplication {

    public static void main(String[] args) {
        List<String> argList = Arrays.asList(args);

        // Detect pipeline mode from the non-option arguments (e.g. "java -jar app.jar pipeline")
        boolean pipelineMode = argList.stream()
                .anyMatch(a -> !a.startsWith("--") && a.equals("pipeline"));

        SpringApplication app = new SpringApplication(CaseIntakeApplication.class);

        // In pipeline mode, do not start a web server.  This is set before the context
        // starts so there are no Tomcat/Netty threads blocking the JVM.
        if (pipelineMode) {
            app.setWebApplicationType(WebApplicationType.NONE);
        }

        ConfigurableApplicationContext ctx = app.run(args);

        if (pipelineMode) {
            // SpringApplication.exit() closes the context and collects exit codes from
            // all ExitCodeGenerator beans (including CaseIntakePipelineRunner).
            int exitCode = SpringApplication.exit(ctx);
            System.exit(exitCode);
        }
    }
}
