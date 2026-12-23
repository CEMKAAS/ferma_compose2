package com.zaroslikov.domain.repository

/** A source movement belongs to a feed batch and cannot be changed independently. */
class FeedSourceLocked : IllegalStateException()
