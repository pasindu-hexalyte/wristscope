package com.hexaapps.wristscope.sensors

/** Raised by sensor sources when hardware refuses to deliver data; the message is user-facing. */
class SensorException(message: String, cause: Throwable? = null) : Exception(message, cause)
