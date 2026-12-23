package com.writeimage.testing.cucumber;

import io.cucumber.plugin.EventListener;
import io.cucumber.plugin.event.EventPublisher;
import io.cucumber.plugin.event.HookTestStep;
import io.cucumber.plugin.event.PickleStepTestStep;
import io.cucumber.plugin.event.Status;
import io.cucumber.plugin.event.Step;
import io.cucumber.plugin.event.TestCase;
import io.cucumber.plugin.event.TestCaseFinished;
import io.cucumber.plugin.event.TestCaseStarted;
import io.cucumber.plugin.event.TestStep;
import io.cucumber.plugin.event.TestStepFinished;
import io.cucumber.plugin.event.TestStepStarted;
import java.util.ArrayList;
import java.util.List;
import javassist.ClassPool;
import javassist.CtClass;
import javassist.CtMethod;
import javassist.NotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.CaseUtils;

@Slf4j
public class CucumberDebugger implements EventListener {
  private static final String METHOD_NOT_FOUND = "method not found";
  private static final CtClass[] EMPTY_CT_CLASS_ARRAY = new CtClass[0];
  private static final ClassPool CLASS_POOL = ClassPool.getDefault();

  private CtMethod methodFromString(String methodSignature) throws NotFoundException {
    if (methodSignature == null) {
      return null;
    }
    int paramsStart = methodSignature.indexOf('(');
    if (paramsStart < 0) {
      return null;
    }
    String fullMethod = methodSignature.substring(0, paramsStart);
    int methodSeparator = fullMethod.lastIndexOf('.');
    String methodName = fullMethod.substring(methodSeparator + 1);
    String className = fullMethod.substring(0, methodSeparator);

    CtClass cls = CLASS_POOL.get(className);
    String[] paramParts =
        methodSignature.substring(paramsStart + 1, methodSignature.length() - 1).split(",");
    List<CtClass> params = new ArrayList<>(paramParts.length);
    for (String param : paramParts) {
      if (StringUtils.isNotBlank(param)) {
        params.add(CLASS_POOL.get(param));
      }
    }
    return cls.getDeclaredMethod(methodName, params.toArray(EMPTY_CT_CLASS_ARRAY));
  }

  @Override
  public void setEventPublisher(EventPublisher publisher) {
    publisher.registerHandlerFor(TestCaseStarted.class, this::testCaseStarted);
    publisher.registerHandlerFor(TestStepStarted.class, this::testStepStarted);
    publisher.registerHandlerFor(TestStepFinished.class, this::testStepFinished);
    publisher.registerHandlerFor(TestCaseFinished.class, this::testCaseFinished);
  }

  public void testCaseStarted(TestCaseStarted testCaseStarted) {
    TestCase testCase = testCaseStarted.getTestCase();
    String uri = testCaseStarted.getTestCase().getUri().toString();
    log.info(
        "%s: %s (%s:%d)"
            .formatted(
                testCase.getKeyword(),
                testCase.getName(),
                uri.substring(10),
                Integer.valueOf(testCase.getLocation().getLine())));
  }

  public void testCaseFinished(TestCaseFinished testCaseFinished) {
    TestCase testCase = testCaseFinished.getTestCase();
    switch (testCaseFinished.getResult().getStatus()) {
      case PASSED:
        log.info(
            "Scenario Result: %s PASSED in %d milliseconds"
                .formatted(
                    testCase.getName(),
                    Long.valueOf(testCaseFinished.getResult().getDuration().toMillis())));
        break;
      case FAILED:
        log.info("Scenario Result: %s FAILED".formatted(testCase.getName()));
        log.error("Scenario FAILED", testCaseFinished.getResult().getError());
        break;
      default:
        log.info(
            "Scenario Result: %s %s"
                .formatted(testCase.getName(), testCaseFinished.getResult().getStatus().name()));
        break;
    }
  }

  private static String convertCamelCaseToSnakeCase(String input) {
    return input
        .replaceAll("([A-Z])(?=[A-Z])", "$1_")
        .replaceAll("([a-z])([A-Z])", "$1_$2")
        .toLowerCase();
  }

  private String getJavaMethodLocation(CtMethod method) {
    if (method == null) {
      return METHOD_NOT_FOUND;
    }
    return "%s.java:%d"
        .formatted(
            method.getDeclaringClass().getSimpleName(),
            Integer.valueOf(method.getMethodInfo().getLineNumber(0)));
  }

  private String getMethodText(TestStep testStep) {
    String methodText = METHOD_NOT_FOUND;
    try {
      CtMethod method = methodFromString(testStep.getCodeLocation());
      if (testStep instanceof PickleStepTestStep pickleTestStep) {
        if (method == null) {
          Step pickleStep = pickleTestStep.getStep();
          log.info(
              "A method matching '%s' was not found.%nSuggested method:%n    @%s(\"%s\")%n    public void %s() {%n    }%n"
                  .formatted(
                      pickleStep.getText(),
                      pickleStep.getKeyword(),
                      pickleStep.getText(),
                      convertCamelCaseToSnakeCase(
                          CaseUtils.toCamelCase(
                              pickleStep.getText(), false, ' ', '\'', '"', '{', '}'))));
        }
        methodText =
            "(%s:%d) (%s)"
                .formatted(
                    pickleTestStep.getUri().toString().substring(10),
                    Integer.valueOf(pickleTestStep.getStep().getLine()),
                    getJavaMethodLocation(method));
      } else {
        methodText =
            "%s (%s)"
                .formatted(method == null ? "" : method.getName(), getJavaMethodLocation(method));
      }
    } catch (NotFoundException e) {
      log.error(METHOD_NOT_FOUND, e);
    }
    return methodText;
  }

  private String getStepText(TestStep testStep) {
    if (testStep instanceof HookTestStep hook) {
      return "    %s %s".formatted(hook.getHookType().name(), getMethodText(testStep));
    } else if (testStep instanceof PickleStepTestStep pickleStep) {
      Step step = pickleStep.getStep();
      return "  %s%s %s".formatted(step.getKeyword(), step.getText(), getMethodText(testStep));
    }
    return null;
  }

  public void testStepStarted(TestStepStarted testStepStarted) {
    String text = getStepText(testStepStarted.getTestStep());
    if (text != null) {
      log.info(text);
    }
  }

  public void testStepFinished(TestStepFinished testStepFinished) {
    if (testStepFinished.getResult().getStatus() == Status.FAILED) {
      log.error("Step FAILED", testStepFinished.getResult().getError());
    }
  }
}
