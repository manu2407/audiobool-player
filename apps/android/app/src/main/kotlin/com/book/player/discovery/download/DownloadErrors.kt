package com.book.player.discovery.download

/** Download failed for a user-facing reason (server refused, IO, no folder). */
open class DownloadException(message: String) : Exception(message)

/** The archive gates this file (login-only / lending). Not an app bug. */
class RestrictedException : DownloadException("restricted")
