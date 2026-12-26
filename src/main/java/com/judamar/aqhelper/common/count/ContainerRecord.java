package com.judamar.aqhelper.common.count;

import java.util.Map;

/** One container block and its items; anchor and span as in {@link ChestSpan}. */
public record ContainerRecord(ContainerKey key, long anchor, byte span, Map<String, ItemCount> items) {}
