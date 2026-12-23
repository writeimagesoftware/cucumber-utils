package com.writeimage.testing.cucumber.glue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class ScenarioContext {
  private enum ReservedKeys {
    NO_RESULT("no method has been invoked in this scenario"),
    VOID("the invoked method returns void, so there is no result"),
    EXCEPTION("the invoked method threw an exception"),
    RESULT,
    PERF_TEST_RESULT,
    INPUT_OBJECT;

    private final String key = "__%s__".formatted(name());
    private final String errorMessageFormat;

    private ReservedKeys() {
      this("Unexpected response %s");
    }

    private ReservedKeys(String errorMessageFormat) {
      this.errorMessageFormat = errorMessageFormat;
    }

    private String getErrorMessage() {
      return errorMessageFormat.formatted(name());
    }
  }

  private static final Set<String> SPECIAL_KEYS =
      Arrays.stream(ReservedKeys.values()).map(k -> k.key).collect(Collectors.toUnmodifiableSet());

  private static final ThreadLocal<Map<String, Object>> CONTEXT = new ThreadLocal<>();

  @Before(order = 1)
  public void newScenario() {
    Map<String, Object> scenarioContext = CONTEXT.get();
    if (scenarioContext == null) {
      scenarioContext = new HashMap<String, Object>();
      CONTEXT.set(scenarioContext);
    } else {
      scenarioContext.clear();
    }
    setResult(ReservedKeys.NO_RESULT);
  }

  @After(order = 1)
  public void endScenario() {
    CONTEXT.remove();
  }

  public void set(String key, Object value) {
    if (SPECIAL_KEYS.contains(key)) {
      throw new IllegalArgumentException("key = " + key);
    }
    setInternal(key, value);
  }

  private void setInternal(String key, Object value) {
    Map<String, Object> scenarioContext = CONTEXT.get();
    if (scenarioContext != null) {
      CONTEXT.get().put(key, value);
    }
  }

  public void setResult(Object result) {
    setInternal(ReservedKeys.RESULT.key, result);
  }

  void setException(Exception result) {
    setResult(ReservedKeys.EXCEPTION);
    setInternal(ReservedKeys.EXCEPTION.key, result);
  }

  public <T> T get(String key, Class<T> cls) {
    Map<String, Object> map = CONTEXT.get();
    return map == null ? null : cls.cast(map.get(key));
  }

  private void setPerformanceTestResults(List<Future<Long>> results) {
    setInternal(ReservedKeys.PERF_TEST_RESULT.key, results);
  }

  @SuppressWarnings("unchecked")
  private List<Future<Long>> getPerformanceTestResults() {
    return get(ReservedKeys.PERF_TEST_RESULT.key, List.class);
  }

  public void executeWhen(final Runnable setup, final Runnable test, final Runnable teardown) {
    executeWhen(
        setup,
        () -> {
          test.run();
          return ReservedKeys.VOID;
        },
        teardown);
  }

  public <T> void executeWhen(final Callable<T> test) {
    executeWhen(null, test, null);
  }

  public <T> void executeWhen(
      final Runnable setup, final Callable<T> test, final Runnable teardown) {
    try {
      setException(null);
      setResult(ReservedKeys.NO_RESULT);
      if (setup != null) {
        setup.run();
      }
      Object result = test.call();
      setResult(result);
    } catch (Exception ex) {
      setException(ex);
    } finally {
      if (teardown != null) {
        teardown.run();
      }
    }
  }

  private Object getRawResult() {
    return get(ReservedKeys.RESULT.key, Object.class);
  }

  public <T> T getResult(Class<T> cls) {
    Object result = getRawResult();
    if (result instanceof ReservedKeys reservedKey) {
      Throwable cause = reservedKey == ReservedKeys.EXCEPTION ? getException() : null;
      throw new IllegalStateException(reservedKey.getErrorMessage(), cause);
    }
    return cls.cast(result);
  }

  public boolean threwException() {
    return getRawResult() == ReservedKeys.EXCEPTION;
  }

  public boolean hasResult() {
    Object result = getRawResult();
    return result != null && !(result instanceof ReservedKeys);
  }

  public Throwable getException() {
    return getException(Exception.class);
  }

  public <T extends Exception> T getException(Class<T> cls) {
    return get(ReservedKeys.EXCEPTION.key, cls);
  }

  public void setInputObject(Object o) {
    setInternal(ReservedKeys.INPUT_OBJECT.key, o);
  }

  public <T> T getInputObject(Class<T> cls) {
    return get(ReservedKeys.INPUT_OBJECT.key, cls);
  }

  public void executeWhen(final Runnable test) {
    executeWhen(null, test, null);
  }

  private static ThreadFactory namedPeformanceThreads(String prefix) {
    AtomicInteger counter = new AtomicInteger(1);
    return runnable -> {
      Thread thread =
          new Thread(
              runnable, "%s-%s".formatted(prefix, Integer.valueOf(counter.getAndIncrement())));
      thread.setDaemon(true);
      return thread;
    };
  }

  public void executePerformanceTest(
      int executions,
      int threads,
      long timeout,
      final Runnable setup,
      final Runnable test,
      final Runnable teardown)
      throws InterruptedException {
    log.info(
        "testing {} executions using {} threads",
        Integer.valueOf(executions),
        Integer.valueOf(threads));

    ExecutorService executor =
        Executors.newFixedThreadPool(threads, namedPeformanceThreads("perf-test"));
    try {
      // warm every thread: each warm-up blocks on the latch until all threads have
      // started one,
      // so the pool must run `threads` of them concurrently, one per thread
      CountDownLatch allWarmed = new CountDownLatch(threads);
      List<Future<Void>> warmups =
          executor.invokeAll(
              Collections.nCopies(threads, new WarmingCallable(allWarmed, setup, test, teardown)),
              timeout,
              TimeUnit.MILLISECONDS);
      Assertions.assertTrue(warmups.stream().noneMatch(Future::isCancelled), "warm-up timed out");

      // run the real executions; invokeAll blocks until all finish or the timeout
      // expires,
      // and cancels (interrupts) anything still running at that point
      List<Future<Long>> results =
          executor.invokeAll(
              Collections.nCopies(executions, new PerformanceTestCallable(setup, test, teardown)),
              timeout,
              TimeUnit.MILLISECONDS);

      Assertions.assertTrue(
          results.stream().noneMatch(Future::isCancelled), "executions timed out");
      setPerformanceTestResults(results);
    } finally {
      executor.shutdownNow();
    }
  }

  @SuppressWarnings("squid:S107")
  public void executePerformanceTest(
      int executions,
      int threads,
      long timeout,
      long passTime,
      int passThreshold,
      final Runnable setup,
      final Runnable test,
      final Runnable teardown) {
    try {
      executePerformanceTest(executions, threads, timeout, setup, test, teardown);
      assertPerformanceTestResults(passTime, passThreshold);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      CancellationException cancellationException =
          new CancellationException("Performance test execution was interrupted");
      cancellationException.initCause(ex);
      throw cancellationException;
    }
  }

  public void assertPerformanceTestResults(long passTime, int passThreshold)
      throws InterruptedException {
    List<Future<Long>> results = getPerformanceTestResults();
    Assertions.assertNotNull(results, "No performance tests were executed");
    int executions = results.size();
    // add the test results to the context
    int passed = 0;
    int failed = 0;
    long total = 0;
    long max = Long.MIN_VALUE;
    long min = Long.MAX_VALUE;
    List<Throwable> causes = new LinkedList<Throwable>();
    for (Future<Long> result : results) {
      try {
        long time = result.get().longValue();
        if (time < passTime) {
          passed++;
        }
        total += time;
        if (time < min) {
          min = time;
        }
        if (time > max) {
          max = time;
        }
      } catch (ExecutionException ex) {
        failed++;
        causes.add(ex.getCause());
      }
    }
    if (failed > 0) {
      causes.forEach(cause -> log.error("performance test exception", cause));
      throw new AssertionError("%d performance tests failed".formatted(Integer.valueOf(failed)));
    }
    int pctPassed = ((passed * 100) / executions);
    String message =
        "expected %d%%, result was %d%% in less than %dms (average was %dms, min was %dms, max was %dms)"
            .formatted(
                Integer.valueOf(passThreshold),
                Integer.valueOf(pctPassed),
                Long.valueOf(passTime),
                Long.valueOf(total / executions),
                Long.valueOf(min),
                Long.valueOf(max));
    log.info(message);
    Assertions.assertTrue(pctPassed >= passThreshold, "number passed below threshold, " + message);
  }

  private class PerformanceTestCallable implements Callable<Long> {
    private final String logPrefix;
    private final Runnable setup;
    private final Runnable test;
    private final Runnable teardown;

    private PerformanceTestCallable(
        final Runnable setup, final Runnable test, final Runnable teardown) {
      this(" ", setup, test, teardown);
    }

    private PerformanceTestCallable(
        String logPrefix, final Runnable setup, final Runnable test, final Runnable teardown) {
      this.logPrefix = logPrefix;
      this.setup = setup;
      this.test = test;
      this.teardown = teardown;
    }

    @Override
    public Long call() throws Exception {
      long time = Long.MAX_VALUE;
      newScenario();
      long threadStart = System.nanoTime();
      try {
        if (setup != null) {
          // setup the test
          setup.run();
        }
        // grab the start time
        long start = System.nanoTime();
        // run the test
        test.run();
        time = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
      } finally {
        try {
          String outcome =
              (time == Long.MAX_VALUE)
                  ? "failed"
                  : "Response time=%dms".formatted(Long.valueOf(time));
          log.info("{}{} {}", Thread.currentThread().getName(), logPrefix, outcome);
          if (teardown != null) {
            teardown.run();
          }
        } finally {
          endScenario();
        }
      }
      // return the execution time
      log.debug("Thread time=" + (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - threadStart)));
      return Long.valueOf(time);
    }
  }

  private class WarmingCallable implements Callable<Void> {
    private final CountDownLatch allWarmed;
    private final PerformanceTestCallable callableToWarm;

    private WarmingCallable(
        CountDownLatch allWarmed,
        final Runnable setup,
        final Runnable test,
        final Runnable teardown) {
      this.allWarmed = allWarmed;
      this.callableToWarm = new PerformanceTestCallable(" warming", setup, test, teardown);
    }

    @Override
    public Void call() throws Exception {
      try {
        callableToWarm.call();
      } finally {
        allWarmed.countDown();
      }
      allWarmed.await();
      return null;
    }
  }
}
