package com.example.data.obd

object ObdSafetyAdvisor {
    fun assess(snapshot: ObdPidSnapshot, dtcs: List<String>): List<String> {
        val findings = mutableListOf<String>()
        val coolant = snapshot.coolantCelsius
        val voltage = snapshot.controlModuleVoltage
        if (coolant != null && coolant >= 115) {
            findings += "Критическая температура ОЖ ($coolant °C): безопасно остановитесь, заглушите двигатель и не открывайте горячую систему охлаждения."
        } else if (coolant != null && coolant >= 105) {
            findings += "Высокая температура ОЖ ($coolant °C): прекратите нагрузку, проверьте вентилятор, уровень ОЖ и циркуляцию."
        }
        if (voltage != null && voltage < 11.5) findings += "Низкое напряжение ECU ($voltage В): проверьте аккумулятор, генератор, ремень и соединения."
        if (voltage != null && voltage > 15.2) findings += "Повышенное напряжение зарядки ($voltage В): возможна неисправность регулятора генератора; ограничьте поездку и проверьте зарядку."
        if (dtcs.any { it.startsWith("P030") }) findings += "Обнаружены коды пропусков воспламенения: при мигающем Check Engine, сильной тряске или запахе топлива остановитесь — возможен перегрев катализатора."
        if (dtcs.any { it in listOf("P0217", "P0218") }) findings += "Код перегрева двигателя/трансмиссии: не продолжайте движение до проверки причины."
        if (findings.isEmpty()) findings += "По доступным PID и кодам критических признаков не выявлено. Это не подтверждает безопасность автомобиля: проверьте тормоза, рулевое управление, шины, утечки и механические шумы."
        return findings
    }
}
