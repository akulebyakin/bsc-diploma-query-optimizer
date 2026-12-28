package io.github.akulebyakin.qopt.boot4;

import io.github.akulebyakin.qopt.collector.BackgroundRuns;
import java.lang.reflect.Field;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Passes the run of a job, listener or activity on to the tasks it gives to a Spring task executor (ADR 0098). The
 * {@link TaskDecorator} of the application stays and runs inside the one of qopt.
 */
class QoptPoolPostProcessor implements BeanPostProcessor {

    private static final Log LOG = LogFactory.getLog(QoptPoolPostProcessor.class);

    private final ObjectProvider<BackgroundRuns> runs;

    QoptPoolPostProcessor(ObjectProvider<BackgroundRuns> runs) {
        this.runs = runs;
    }

    /** Before the executor creates its pool, which may keep the decorator of that moment. */
    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) {
        try {
            if (bean instanceof ThreadPoolTaskExecutor pool) {
                pool.setTaskDecorator(passOn(own(pool, ThreadPoolTaskExecutor.class)));
            } else if (bean instanceof SimpleAsyncTaskExecutor threads) {
                threads.setTaskDecorator(passOn(own(threads, SimpleAsyncTaskExecutor.class)));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.info("qopt collector reports the SQL of executor '" + beanName + "' under OTHER: "
                    + e.getClass().getName());
        }
        return bean;
    }

    private TaskDecorator passOn(TaskDecorator own) {
        return task -> {
            Runnable decorated = own == null ? task : own.decorate(task);
            BackgroundRuns active = runs.getIfAvailable();
            return active == null ? decorated : active.passOn(decorated);
        };
    }

    /** The decorator that the application has set; Spring has no getter for it. */
    private static TaskDecorator own(Object executor, Class<?> type) throws ReflectiveOperationException {
        Field field = type.getDeclaredField("taskDecorator");
        field.setAccessible(true);
        return (TaskDecorator) field.get(executor);
    }
}
