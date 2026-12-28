package io.github.akulebyakin.qopt.temporal;

import io.temporal.spring.boot.TemporalOptionsCustomizer;
import io.temporal.worker.WorkerFactoryOptions;
import java.lang.reflect.Modifier;
import java.util.function.UnaryOperator;
import org.aopalliance.intercept.MethodInterceptor;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.core.ResolvableType;

/**
 * Puts the interceptor into the options of the Temporal Spring Boot starter (ADR 0098). Older starters, e.g. 1.22.3,
 * ignore {@code WorkerInterceptor} beans, and a customizer of the application can replace the list. So the interceptor
 * is added after that customizer, or by a customizer of its own if there is none.
 */
class QoptWorkerFactoryCustomizer implements BeanFactoryPostProcessor, BeanPostProcessor {

    private static final Log LOG = LogFactory.getLog(QoptWorkerFactoryCustomizer.class);
    private static final String OWN = "qoptWorkerFactoryOptionsCustomizer";

    private final ObjectProvider<QoptTemporalInterceptor> interceptor;

    QoptWorkerFactoryCustomizer(ObjectProvider<QoptTemporalInterceptor> interceptor) {
        this.interceptor = interceptor;
    }

    /** An old starter accepts one customizer only, so an own one is added only if the application has none. */
    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beans) {
        ResolvableType type = ResolvableType.forClassWithGenerics(TemporalOptionsCustomizer.class,
                WorkerFactoryOptions.Builder.class);
        if (beans instanceof BeanDefinitionRegistry registry && beans.getBeanNamesForType(type, true, false).length == 0) {
            registry.registerBeanDefinition(OWN, new RootBeanDefinition(Own.class, () -> new Own(this::withInterceptor)));
        }
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!(bean instanceof TemporalOptionsCustomizer) || bean instanceof Own || !mayBuildFactoryOptions(bean)) {
            return bean;
        }
        try {
            ProxyFactory proxy = new ProxyFactory(bean);
            proxy.setProxyTargetClass(!Modifier.isFinal(bean.getClass().getModifiers()));
            proxy.addAdvice((MethodInterceptor) call -> {
                Object result = call.proceed();
                return result instanceof WorkerFactoryOptions.Builder options ? withInterceptor(options) : result;
            });
            return proxy.getProxy(bean.getClass().getClassLoader());
        } catch (RuntimeException e) {
            LOG.warn("qopt-temporal could not extend the customizer '" + beanName + "': " + e.getClass().getName());
            return bean;
        }
    }

    /** False for a customizer of other options; the type of a lambda is unknown, so its result decides. */
    private static boolean mayBuildFactoryOptions(Object customizer) {
        Class<?> options = ResolvableType.forClass(customizer.getClass()).as(TemporalOptionsCustomizer.class)
                .getGeneric(0).resolve();
        return options == null || options == WorkerFactoryOptions.Builder.class;
    }

    private WorkerFactoryOptions.Builder withInterceptor(WorkerFactoryOptions.Builder options) {
        QoptTemporalInterceptor own = interceptor.getIfAvailable();
        return own == null ? options : own.addTo(options);
    }

    private record Own(UnaryOperator<WorkerFactoryOptions.Builder> change)
            implements TemporalOptionsCustomizer<WorkerFactoryOptions.Builder> {

        @Override
        public WorkerFactoryOptions.Builder customize(WorkerFactoryOptions.Builder options) {
            return change.apply(options);
        }
    }
}
