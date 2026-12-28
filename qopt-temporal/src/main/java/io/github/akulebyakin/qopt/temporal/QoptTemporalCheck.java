package io.github.akulebyakin.qopt.temporal;

import io.temporal.worker.WorkerFactory;
import io.temporal.worker.WorkerFactoryOptions;
import java.lang.reflect.Field;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;

/** Warns at the start about Temporal workers whose activities would not be recorded (ADR 0098). */
class QoptTemporalCheck implements SmartInitializingSingleton {

    private static final Log LOG = LogFactory.getLog(QoptTemporalCheck.class);

    private final ConfigurableListableBeanFactory beans;

    QoptTemporalCheck(ConfigurableListableBeanFactory beans) {
        this.beans = beans;
    }

    @Override
    public void afterSingletonsInstantiated() {
        try {
            for (String name : beans.getBeanNamesForType(WorkerFactory.class, false, false)) {
                if (beans.containsSingleton(name) && beans.getBean(name) instanceof WorkerFactory factory
                        && !QoptTemporalInterceptor.isIn(options(factory).getWorkerInterceptors())) {
                    LOG.warn("qopt does not record the activities of WorkerFactory '" + name
                            + "': pass its options through QoptTemporalInterceptor.addTo(options)");
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.debug("qopt could not check the Temporal workers", e);
        }
    }

    /** The SDK has no getter for the options of a factory. */
    private static WorkerFactoryOptions options(WorkerFactory factory) throws ReflectiveOperationException {
        Field field = WorkerFactory.class.getDeclaredField("factoryOptions");
        field.setAccessible(true);
        return (WorkerFactoryOptions) field.get(factory);
    }
}
