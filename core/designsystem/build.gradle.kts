plugins {
    id("foyarr.android.library")
    id("foyarr.android.compose")
}

dependencies {
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.tv.material)
    implementation(libs.androidx.activity.compose)
}
