package com.fixmate.dto;

import java.util.List;

public record AskResponse(String answer, List<Source> sources) {
}
