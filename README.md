<div align="center">

<img src="android/app/src/main/res/drawable-nodpi/foxrezka_logo.png" alt="Логотип FOXrezka" width="160">

#  FOXrezka

### Кино и сериалы — в одном Android-приложении

Лёгкий Android-клиент для Rezka с быстрым каталогом, поиском и встроенным
видеоплеером.

[**⬇ Скачать FOXrezka**](https://github.com/Latkovsky/FOXrezka/releases/latest)
&nbsp; · &nbsp;
[Исходный код](https://github.com/Latkovsky/FOXrezka/tree/release/1.16.001)

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
![Rust](https://img.shields.io/badge/Core-Rust-orange?logo=rust&logoColor=white)
[![Последний релиз](https://img.shields.io/github/v/release/Latkovsky/FOXrezka?display_name=tag&sort=semver&label=релиз)](https://github.com/Latkovsky/FOXrezka/releases/latest)
[![Загрузки](https://img.shields.io/github/downloads/Latkovsky/FOXrezka/total?label=загрузки)](https://github.com/Latkovsky/FOXrezka/releases)
</div>

---

## Возможности

| | |
|---|---|
| **Каталог** | Фильмы, сериалы, мультфильмы, аниме и дорамы. Страницы каталога загружаются параллельно и поддерживают пагинацию. |
| **Поиск** | Поиск по каталогу с отдельной историей запросов. |
| **Просмотр** | Полноэкранный плеер с выбором качества, озвучки, скорости и серии, переходом между сериями и сохранением позиции. |
| **Профиль** | История, продолжение просмотра, избранное и списки «Смотрю», «В планах», «Просмотрено» и «Заброшено». |
| **Обновления** | Проверка новых версий через GitHub Releases не чаще одного раза за 12 часов. |
| **Стабильность** | Подтверждение выхода, повторные сетевые запросы и кэширование фильтрации дорам. |

## Последняя версия

**1.16.001** · [скачать APK](https://github.com/Latkovsky/FOXrezka/releases/tag/1.16.001)

- исправлена смена озвучки в плеере для сериалов;
- добавлено подтверждение выхода из приложения;
- ускорена загрузка раздела дорам;
- добавлено отслеживание новых серий в списке «Смотрю»;
- обновлён экран деталей и отображение постеров.

## Установка

**[Скачать последнюю версию FOXrezka для Android](https://github.com/Latkovsky/FOXrezka/releases/latest)**

Скачайте APK из последнего релиза, откройте его на телефоне и подтвердите установку. При необходимости разрешите установку приложений из выбранного источника в настройках Android.

## Важно

- Подборки и доступные карточки зависят от содержимого сайта Rezka и могут меняться.
- Для загрузки постеров нужен доступ к `static.hdrezka.ac`; доступность видео зависит от сторонних CDN и сети.
- Набор озвучек и вариантов качества зависит от выбранного материала и аккаунта.
- История, продолжение просмотра и избранное хранятся на устройстве и не синхронизируются с аккаунтом Rezka.
- FOXrezka — независимый сторонний клиент, не связанный с администрацией Rezka.
- Репозиторий публичный, но лицензия не предоставлена. Публичный просмотр кода не означает разрешения на его использование или распространение.

<details>
<summary>Разработка и сборка</summary>

Для сборки нужны JDK 17, Rust, `cargo-ndk`, Android SDK (platform 34, build-tools 34, NDK 27) и Gradle 8.9.

```bash
./build.sh
```

Скрипт собирает Rust-ядро и APK для `arm64-v8a` и `x86_64`. Если подключён телефон с включённой USB-отладкой, APK устанавливается автоматически.

Для установки APK вручную:

```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

**Стек:** Kotlin · Jetpack Compose · AndroidX Media3 · Rust · UniFFI

</details>
