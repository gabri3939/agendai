package com.agendai.catalog.dto;

import java.time.LocalTime;

public record WorkingHourResponse(int dayOfWeek, LocalTime start, LocalTime end) {}
