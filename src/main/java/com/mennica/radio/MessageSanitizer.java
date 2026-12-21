/*
 * Adapted from the MessageSanitizer approach in Clan Chat Webhook.
 * Copyright (c) 2023, Joshua Blackman.
 * Licensed under the BSD 2-Clause License; see THIRD_PARTY_NOTICES.md.
 */
package com.mennica.radio;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.ChatMessageType;

/**
 * Normalizes supported game message formatting before parsing. Derived from the credited Clan Chat Webhook approach; no network, UI or game actions.
 */
final class MessageSanitizer
{
    // RuneLite variable tags can define both a value and a formatter:
    // <int_value_0=1746417:spacer>, followed by <int_value_0>.
    // The formatter belongs to the definition, not necessarily the reference.
    private static final Pattern VALUE_TAG = Pattern.compile(
        "<([a-z_]+_\\d+)(?:=([^:>]*)?(?::(\\w+))?|:(\\w+))?>"
    );

    private MessageSanitizer() {}

    static String sanitize(String message, ChatMessageType messageType)
    {
        if (message == null) return "";
        String normalized = message.replace((char) 160, ' ')
            .replace("<lt>", "<")
            .replace("<gt>", ">");
        if (messageType == ChatMessageType.CLAN_MESSAGE)
        {
            normalized = resolveVariables(normalized);
        }
        return normalized.replaceAll("<img=\\d+>", "");
    }

    private static String resolveVariables(String message)
    {
        Map<String, VariableValue> values = new HashMap<>();
        Matcher tag = VALUE_TAG.matcher(message);
        StringBuffer result = new StringBuffer();
        while (tag.find())
        {
            String name = tag.group(1);
            String value = tag.group(2);
            String inlineFormat = tag.group(3);
            String referenceFormat = tag.group(4);
            String replacement;

            if (value != null)
            {
                values.put(name, new VariableValue(value, inlineFormat));
                replacement = "";
            }
            else if (values.containsKey(name))
            {
                VariableValue stored = values.get(name);
                String format = referenceFormat != null ? referenceFormat : stored.format;
                replacement = formatValue(stored.value, format);
            }
            else
            {
                replacement = tag.group();
            }
            tag.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        tag.appendTail(result);
        return result.toString();
    }

    private static String formatValue(String value, String format)
    {
        if ("spacer".equals(format) && value.matches("-?\\d+"))
        {
            return String.format(Locale.US, "%,d", new BigInteger(value));
        }
        return value;
    }

    private static final class VariableValue
    {
        private final String value;
        private final String format;

        private VariableValue(String value, String format)
        {
            this.value = value;
            this.format = format;
        }
    }
}
