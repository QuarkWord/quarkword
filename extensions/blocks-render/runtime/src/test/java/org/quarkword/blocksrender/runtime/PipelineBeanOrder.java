package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.InjectableBean;
import io.quarkus.arc.InstanceHandle;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.ForBlock;

/**
 * The filter beans of this module's main classes in the order {@link Pipeline} runs them: every class with a CDI
 * scope that is a {@link BlockPreRender}, {@link BlockDataFilter} or {@link BlockOutputFilter}, handed to
 * {@code Pipeline.fromBeans} as the bean metadata ArC gives (the {@code @Priority} value, the {@link ForBlock}
 * qualifier, the bean class), so the order is the one an application gets.
 */
public final class PipelineBeanOrder {

    private PipelineBeanOrder() {}

    /**
     * The simple class names by hook: {@code pre_render_block}, {@code render_block_data}, {@code render_block} and
     * {@code render_block_<name>} for each {@link ForBlock} name.
     */
    public static Map<String, List<String>> ofMainBeans() {
        List<Class<?>> beans = mainBeans();
        List<InstanceHandle<BlockPreRender>> preRender = new ArrayList<>();
        List<InstanceHandle<BlockDataFilter>> data = new ArrayList<>();
        List<InstanceHandle<BlockOutputFilter>> output = new ArrayList<>();
        for (Class<?> bean : beans) {
            if (BlockPreRender.class.isAssignableFrom(bean)) {
                preRender.add(handle(bean, BlockPreRender.class));
            }
            if (BlockDataFilter.class.isAssignableFrom(bean)) {
                data.add(handle(bean, BlockDataFilter.class));
            }
            if (BlockOutputFilter.class.isAssignableFrom(bean)) {
                output.add(handle(bean, BlockOutputFilter.class));
            }
        }
        Pipeline.FilterSet set = Pipeline.fromBeans(preRender, data, List.of(), output);
        Map<String, List<String>> out = new LinkedHashMap<>();
        out.put("pre_render_block", names(set.preRender()));
        out.put("render_block_data", names(set.data()));
        out.put("render_block", names(set.output()));
        set.named().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> out.put("render_block_" + e.getKey(), names(e.getValue())));
        return out;
    }

    /** The {@code @Priority} of a bean class, as ArC reads it (0 without one). */
    public static int priority(Class<?> bean) {
        Priority priority = bean.getAnnotation(Priority.class);
        return priority == null ? 0 : priority.value();
    }

    private static List<String> names(List<?> filters) {
        return filters.stream().map(Object::toString).toList();
    }

    @SuppressWarnings("unchecked")
    private static <F> InstanceHandle<F> handle(Class<?> bean, Class<F> type) {
        Set<Annotation> qualifiers = new LinkedHashSet<>();
        ForBlock forBlock = bean.getAnnotation(ForBlock.class);
        if (forBlock != null) {
            qualifiers.add(forBlock);
        }
        F instance = (F) Proxy.newProxyInstance(
                PipelineBeanOrder.class.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
                    if (method.getName().equals("toString")) {
                        return bean.getSimpleName();
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        InjectableBean<F> metadata = (InjectableBean<F>) Proxy.newProxyInstance(
                PipelineBeanOrder.class.getClassLoader(),
                new Class<?>[] {InjectableBean.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getPriority" -> priority(bean);
                    case "getQualifiers" -> qualifiers;
                    case "getBeanClass" -> bean;
                    case "toString" -> bean.getName();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        return (InstanceHandle<F>) Proxy.newProxyInstance(
                PipelineBeanOrder.class.getClassLoader(),
                new Class<?>[] {InstanceHandle.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> instance;
                    case "getBean" -> metadata;
                    case "toString" -> bean.getName();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /** The concrete classes with a CDI scope under this module's main class directory. */
    private static List<Class<?>> mainBeans() {
        Path root;
        try {
            root = Path.of(Pipeline.class
                    .getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
        List<Class<?>> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file :
                    files.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                String relative = root.relativize(file).toString();
                String name = relative.substring(0, relative.length() - ".class".length())
                        .replace('/', '.');
                if (name.contains("$")) {
                    continue;
                }
                Class<?> type;
                try {
                    type = Class.forName(name, false, PipelineBeanOrder.class.getClassLoader());
                } catch (ClassNotFoundException e) {
                    throw new IllegalStateException(e);
                }
                if (type.isInterface() || Modifier.isAbstract(type.getModifiers())) {
                    continue;
                }
                if (type.isAnnotationPresent(ApplicationScoped.class)
                        || type.isAnnotationPresent(Singleton.class)
                        || type.isAnnotationPresent(Dependent.class)
                        || type.isAnnotationPresent(RequestScoped.class)) {
                    out.add(type);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }
}
