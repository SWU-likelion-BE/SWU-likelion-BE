package com.afterme.backend.handoverdocument.dto;

import java.time.Instant;

public record DocumentReadResponse(Instant firstReadAt, Instant lastReadAt, Instant acknowledgedAt) {}
