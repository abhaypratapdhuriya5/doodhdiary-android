# 🥛 DoodhDiary

**A Simple and Smart Dairy Management Application for Android**

DoodhDiary is an Android application designed to make daily milk delivery and dairy payment management easier. It helps users maintain milk delivery records, calculate earnings, track payments, and organize their dairy transactions in one place.

The project focuses on simplicity, accurate calculations, reliable data management, and cloud synchronization across multiple devices.

## ✨ Features

- **Daily Milk Records:** Maintain date-wise milk delivery entries with quantity and price per litre.
- **Automatic Calculations:** Automatically calculate daily earnings based on milk quantity and rate.
- **Earnings Summary:** View your milk delivery earnings over different time periods.
- **Payment Tracking:** Keep track of received payments and outstanding balances.
- **Flexible Payment Periods:** Support for weekly, monthly, and custom date-range payment tracking.
- **Partial Payment Management:** Organize payments received in multiple installments.
- **Cloud Synchronization:** Sync user data across multiple devices using Firebase.
- **Google Sign-In:** Authenticate users with their Google accounts.
- **Financial History:** Maintain organized records of milk deliveries and payments.

*Note: Feature availability may vary depending on the current project version.*

## 🛠️ Tech Stack

| Technology | Purpose |
|---|---|
| Kotlin | Android application development |
| Jetpack Compose | User interface |
| Firebase Authentication | User authentication |
| Cloud Firestore | Cloud database and synchronization |
| Android SDK | Android platform |

## ☁️ Cloud Synchronization

DoodhDiary uses Firebase Authentication and Cloud Firestore to maintain user data.

- Google account-based authentication.
- User-specific data associated with Firebase UID.
- Cloud-based data synchronization.
- Access to records across multiple devices using the same account.

The application is designed to work within Firebase's available free-tier limits, subject to Firebase quotas and configuration.

## 🚀 Getting Started

To explore or build the project locally:

1. Clone this repository:

   ```bash
   git clone https://github.com/abhaypratapdhuriya5/doodhdiary-android.git
   ```

2. Open the project in Android Studio.

3. Configure Firebase for the Android application.

4. Add your own `google-services.json` file to the appropriate app module directory.

5. Sync the Gradle project and build the application.

**Important:** Firebase configuration and project-specific settings may need to be adjusted according to your local development environment.

## 🔐 Security

This repository should not contain sensitive credentials or private configuration files.

Never commit:

- Firebase service account private keys.
- API keys that should remain secret.
- Signing keystores and passwords.
- Private credentials or tokens.
- Personal user data.

Use appropriate Firebase Security Rules to protect individual users' records.

## ⚡ Development Focus

DoodhDiary is an actively evolving project. Current development priorities include:

- Improving application startup performance.
- Making scrolling and navigation smoother.
- Optimizing Firestore queries and data loading.
- Reducing unnecessary processing and recompositions.
- Maintaining accurate financial calculations.
- Improving reliability and multi-device synchronization.

## 🗺️ Future Improvements

Potential areas of further development include:

- More detailed financial analytics.
- Improved payment reports.
- Better data visualization.
- Further performance optimization.
- Additional usability improvements.

## 🤝 Contributing

Suggestions, bug reports, and constructive feedback are welcome.

Please describe issues clearly and include relevant screenshots or steps to reproduce a problem when reporting a bug.

## 📄 License

No open-source license has currently been specified for this project. All rights remain with the project owner unless a license is added.

---

**DoodhDiary — Making Dairy Record Management Simpler.** 🥛
