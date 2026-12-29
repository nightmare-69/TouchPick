# TouchPick 👆

A simple multi-touch Android game. Everyone puts a finger on the screen, and after 3 seconds the app randomly picks one finger. Only the chosen finger's white circle stays on the screen, so everyone can see who was picked.

## 🎮 How to play

1. Open the app. You see an orange-to-purple animated screen.
2. Put one or more fingers on the screen. Each finger gets a white circle that follows it.
3. Keep your fingers still for 3 seconds. The app picks one finger at random.
4. The other circles disappear, and only the chosen one stays.
5. Touch the screen again to start a new round.

## ✨ Features

- Multi-touch support (several fingers at once)
- White circle for each finger, following its movement
- 3-second timer that restarts when fingers are added or removed
- Random pick, with all other circles removed
- Animated background and touch effects

## 📁 Project structure

```
TouchIT/
├── app/
│   └── src/main/
│       ├── AndroidManifest.xml          # App name, icon, permissions
│       ├── java/com/example/touchpick/
│       │   ├── MainActivity.java        # Starts the app and shows the game
│       │   └── TouchView.java           # Touch handling, circles, timer, pick
│       └── res/                         # Icons, colors, text
├── gradle/                              # Gradle version and settings
├── gradlew, gradlew.bat                 # Build scripts
└── build.gradle.kts, settings.gradle.kts
```

## 🛠️ Build it

You need **Java 17** and the **Android SDK**. You do not need Android Studio.

```
gradlew assembleDebug
```

The APK will be created at:

```
app/build/outputs/apk/debug/app-debug.apk
```

Install it on your Android phone by copying the file over, or with:

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 📱 Requirements

- Android 7.0 (API 24) or newer
- A phone with a touchscreen that supports multi-touch

## 📄 License

This project is for personal and learning use.
