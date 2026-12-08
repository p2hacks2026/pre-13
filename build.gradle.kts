// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false

    // chaquopy を利用するための記述
    // version から false の部分まで必要っぽい
    id("com.chaquo.python") version "17.2.0" apply false
}


// chaquopy を利用するための記述
buildscript {
    repositories {
        maven ( url = "https://chaquo.com/maven" )
        google()
        mavenCentral()
    }
    dependencies {
        classpath("com.chaquo.python:gradle:17.2.0")
    }
}