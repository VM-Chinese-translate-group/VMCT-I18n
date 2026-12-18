package top.vmct.i18n;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;

public final class FabricVanillaResources {
    private static volatile Path runtime;

    private FabricVanillaResources() {}

    static void use(Path path) {
        runtime = path;
    }

    // Minecraft 1.21.11's vanilla built-in pack source provides the current client or server pack type.
    public static void add(Object source, Consumer<Object> accept) {
        try {
            var sourceClass = minecraft("class_7678"); // BuiltInPackSource
            var typeField = sourceClass.getDeclaredField("field_40041");
            typeField.setAccessible(true);
            Object type = typeField.get(source);

            var component = minecraft("class_2561");
            Object name = component.getMethod("method_43470", String.class).invoke(null, "VMCT Localization Patches");
            var packSource = minecraft("class_5352");
            Object builtin = packSource.getField("field_25348").get(null);
            var locationInfo = minecraft("class_9224");
            Object location = locationInfo.getConstructor(String.class, component, packSource, Optional.class)
                    .newInstance("vmct_i18n", name, builtin, Optional.empty());
            var resourcesSupplier = minecraft("class_3288$class_7680");
            Object supplier = minecraft("class_3258$class_8615").getConstructor(Path.class).newInstance(runtime);
            var positionType = minecraft("class_3288$class_3289");
            Object top = positionType.getField("field_14280").get(null);
            var selectionType = minecraft("class_9225");
            Object selection = selectionType.getConstructor(boolean.class, positionType, boolean.class)
                    .newInstance(true, top, false);
            Object pack = minecraft("class_3288") // Pack.readMetaAndCreate
                    .getMethod("method_45275", locationInfo, resourcesSupplier, minecraft("class_3264"), selectionType)
                    .invoke(null, location, supplier, type, selection);
            if (pack == null) {
                PatchRepository.info("Minecraft could not read Fabric's built-in localization pack.");
                return;
            }
            accept.accept(pack);
        } catch (ReflectiveOperationException | LinkageError error) {
            PatchRepository.info("Could not register Fabric's built-in localization pack. " + error);
        }
    }

    private static Class<?> minecraft(String name) throws ClassNotFoundException {
        return Class.forName("net.minecraft." + name);
    }
}
