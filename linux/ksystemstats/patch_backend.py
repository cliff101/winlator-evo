#!/usr/bin/env python3
# Adds Android's Adreno GPU to ksystemstats' Linux GPU backend. Usage: patch_backend.py <plugins/gpu/LinuxBackend.cpp>
import sys

path = sys.argv[1]
source = open(path).read()

include = '#include "LinuxAmdGpu.h"\n'
end_of_start = '    udev_enumerate_unref(enumerate);\n}\n'
assert include in source and end_of_start in source, "LinuxBackend.cpp changed upstream"

source = source.replace(include, '#include <QFile>\n\n#include "LinuxAdrenoGpu.h"\n' + include, 1)
source = source.replace(end_of_start, '''    udev_enumerate_unref(enumerate);

    // the kgsl driver of Qualcomm Adreno GPUs on Android has no DRM device
    const QString kgslPath = QStringLiteral("/sys/class/kgsl/kgsl-3d0");
    if (m_devices.isEmpty() && QFile::exists(kgslPath)) {
        auto gpu = new LinuxAdrenoGpu{QStringLiteral("gpu0"), i18nc("@title %1 is GPU number", "GPU %1", 1), kgslPath};
        gpu->initialize();
        m_devices.append(gpu);
        Q_EMIT deviceAdded(gpu);
    }
}
''', 1)
open(path, "w").write(source)
