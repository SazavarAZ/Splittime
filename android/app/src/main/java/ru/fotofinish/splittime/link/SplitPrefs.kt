package ru.fotofinish.splittime.link

import android.content.SharedPreferences

/**
 * Настройки приложения, где пароли и ключи лежат в отдельном файле: он исключён из резервной копии
 * (`backup_rules.xml`, `data_extraction_rules.xml`), остальное в копию по-прежнему входит.
 * На iPhone те же значения хранит Keychain.
 */
class SplitPrefs(private val main: SharedPreferences, private val secret: SharedPreferences) : SharedPreferences {
    init {
        // Прежние версии держали секреты в общем файле: сначала записать на новое место, потом стереть.
        val old = main.all.filterKeys { it in SECRET }
        if (old.isNotEmpty()) {
            val moved = secret.edit()
            old.forEach { (key, value) -> (value as? String)?.let { moved.putString(key, it) } }
            if (moved.commit()) main.edit().also { e -> old.keys.forEach { e.remove(it) } }.commit()
        }
    }

    private fun of(key: String?) = if (key in SECRET) secret else main

    override fun getAll(): Map<String, *> = main.all + secret.all
    override fun getString(key: String?, defValue: String?): String? = of(key).getString(key, defValue)
    override fun getStringSet(key: String?, defValues: Set<String>?): Set<String>? = of(key).getStringSet(key, defValues)
    override fun getInt(key: String?, defValue: Int) = of(key).getInt(key, defValue)
    override fun getLong(key: String?, defValue: Long) = of(key).getLong(key, defValue)
    override fun getFloat(key: String?, defValue: Float) = of(key).getFloat(key, defValue)
    override fun getBoolean(key: String?, defValue: Boolean) = of(key).getBoolean(key, defValue)
    override fun contains(key: String?) = of(key).contains(key)
    override fun edit(): SharedPreferences.Editor = Both(main.edit(), secret.edit())

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        main.registerOnSharedPreferenceChangeListener(listener)
        secret.registerOnSharedPreferenceChangeListener(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        main.unregisterOnSharedPreferenceChangeListener(listener)
        secret.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private class Both(private val main: SharedPreferences.Editor, private val secret: SharedPreferences.Editor) : SharedPreferences.Editor {
        private fun put(key: String?, write: SharedPreferences.Editor.() -> Unit) = apply { (if (key in SECRET) secret else main).write() }

        override fun putString(key: String?, value: String?) = put(key) { putString(key, value) }
        override fun putStringSet(key: String?, values: Set<String>?) = put(key) { putStringSet(key, values) }
        override fun putInt(key: String?, value: Int) = put(key) { putInt(key, value) }
        override fun putLong(key: String?, value: Long) = put(key) { putLong(key, value) }
        override fun putFloat(key: String?, value: Float) = put(key) { putFloat(key, value) }
        override fun putBoolean(key: String?, value: Boolean) = put(key) { putBoolean(key, value) }
        override fun remove(key: String?) = put(key) { remove(key) }
        override fun clear() = apply { main.clear(); secret.clear() }
        override fun commit(): Boolean { val a = secret.commit(); return main.commit() && a }
        override fun apply() { secret.apply(); main.apply() }
    }

    companion object {
        const val FILE = "secrets"
        val SECRET = setOf(
            "password", "rejected", "bridge.owner", "cloud.key", "cloud.secret",
            "tg.token", "yadisk.token", "coach.token", "editor.key",
        )
    }
}
