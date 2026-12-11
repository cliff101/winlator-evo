// SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL

#pragma once

#include "GpuDevice.h"

namespace KSysGuard
{
    class SysFsSensor;
}

// A Qualcomm Adreno GPU of an Android device: its kgsl driver has no DRM device, only its own sysfs files
class LinuxAdrenoGpu : public GpuDevice
{
    Q_OBJECT

public:
    LinuxAdrenoGpu(const QString &id, const QString &name, const QString &path);

    void initialize() override;
    void update() override;

protected:
    void makeSensors() override;

private:
    QString m_path;
    QList<KSysGuard::SysFsSensor *> m_sysFsSensors;
};
