package com.adtnext.eclipse;

final class Templates {
    static final String MANIFEST = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="{pkg}">

                <application
                    android:label="@string/app_name"
                    android:theme="@android:style/Theme.Material.Light">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
            """;

    static final String STRINGS = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string name="app_name">{label}</string>
                <string name="hello">Halo dari ADT Next!</string>
            </resources>
            """;

    static final String LAYOUT = """
            <?xml version="1.0" encoding="utf-8"?>
            <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                android:layout_width="match_parent"
                android:layout_height="match_parent"
                android:gravity="center"
                android:orientation="vertical">

                <TextView
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:text="@string/hello"
                    android:textSize="22sp" />
            </LinearLayout>
            """;

    static final String ACTIVITY = """
            package {pkg};

            import android.app.Activity;
            import android.os.Bundle;

            public class MainActivity extends Activity {
                @Override
                protected void onCreate(Bundle savedInstanceState) {
                    super.onCreate(savedInstanceState);
                    setContentView(R.layout.activity_main);
                }
            }
            """;

    static final String IVY = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ivy-module version="2.0">
                <info organisation="app" module="app"/>
                <configurations><conf name="default"/></configurations>
                <dependencies>
                    <dependency org="androidx.appcompat" name="appcompat" rev="1.7.0" conf="default->default"/>
                    <!-- Mencegah kelas Kotlin ganda. -->
                    <override org="org.jetbrains.kotlin" rev="1.8.22"/>
                </dependencies>
            </ivy-module>
            """;

    private Templates() {
    }
}
