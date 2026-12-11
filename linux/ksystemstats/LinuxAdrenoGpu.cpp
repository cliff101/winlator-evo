// SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL

#include "LinuxAdrenoGpu.h"

#include <QFile>

#include <systemstats/SysFsSensor.h>

static QByteArray readSysFs(const QString &path)
{
    QFile file(path);
    return file.open(QIODevice::ReadOnly) ? file.readAll().trimmed() : QByteArray();
}

LinuxAdrenoGpu::LinuxAdrenoGpu(const QString &id, const QString &name, const QString &path)
    : GpuDevice(id, name)
    , m_path(path)
{
}

void LinuxAdrenoGpu::initialize()
{
    GpuDevice::initialize();

    // "Adreno830v2"
    QByteArray model = readSysFs(m_path + QStringLiteral("/gpu_model"));
    if (model.startsWith("Adreno")) {
        model.insert(6, ' ');
        model.truncate(model.indexOf('v') > 0 ? model.indexOf('v') : model.size());
    }
    m_nameProperty->setValue(model.isEmpty() ? name() : QString::fromLatin1(model));
    m_coreFrequencyProperty->setMax(readSysFs(m_path + QStringLiteral("/devfreq/max_freq")).toLongLong() / 1000000);
}

void LinuxAdrenoGpu::update()
{
    for (auto sensor : std::as_const(m_sysFsSensors)) {
        sensor->update();
    }
}

void LinuxAdrenoGpu::makeSensors()
{
    m_nameProperty = new KSysGuard::SensorProperty(QStringLiteral("name"), this);
    m_totalVramProperty = new KSysGuard::SensorProperty(QStringLiteral("totalVram"), this);
    m_usedVramProperty = new KSysGuard::SensorProperty(QStringLiteral("usedVram"), this);
    m_memoryFrequencyProperty = new KSysGuard::SensorProperty(QStringLiteral("memoryFrequency"), QStringLiteral("memoryFrequency"), 0, this);
    m_powerProperty = new KSysGuard::SensorProperty(QStringLiteral("power"), QStringLiteral("power"), 0, this);

    // "12 %"
    auto sensor = new KSysGuard::SysFsSensor(QStringLiteral("usage"), m_path + QStringLiteral("/gpu_busy_percentage"), 0, this);
    sensor->setConvertFunction([](const QByteArray &input) {
        return std::atoi(input.constData());
    });
    m_usageProperty = sensor;
    m_sysFsSensors << sensor;

    sensor = new KSysGuard::SysFsSensor(QStringLiteral("coreFrequency"), m_path + QStringLiteral("/devfreq/cur_freq"), 0, this);
    sensor->setConvertFunction([](const QByteArray &input) {
        return input.trimmed().toLongLong() / 1000000;
    });
    m_coreFrequencyProperty = sensor;
    m_sysFsSensors << sensor;

    // millidegrees
    sensor = new KSysGuard::SysFsSensor(QStringLiteral("temperature"), m_path + QStringLiteral("/temp"), 0, this);
    sensor->setConvertFunction([](const QByteArray &input) {
        return input.trimmed().toLongLong() / 1000;
    });
    m_temperatureProperty = sensor;
    m_sysFsSensors << sensor;
}

#include "moc_LinuxAdrenoGpu.cpp"
