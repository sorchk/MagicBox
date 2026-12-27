package com.magicbox.webview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class ServerCatalog {
    static final int QUICK_RECENT_LIMIT = 5;
    static final int MAX_GROUP_LENGTH = 20;

    enum Filter {
        ALL,
        FAVORITES,
        COMMON,
        RECENT,
        GROUP,
        UNGROUPED
    }

    private ServerCatalog() {
    }

    static String normalizeQuery(String query) {
        return query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
    }

    static String displayUrl(String url) {
        if (url == null) {
            return "";
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://")) {
            return url.substring(8);
        }
        if (lower.startsWith("http://")) {
            return url.substring(7);
        }
        return url;
    }

    static String cleanGroup(String raw) {
        return raw == null ? "" : raw.trim();
    }

    static boolean isReservedGroup(String name) {
        String cleaned = cleanGroup(name);
        return "全部".equals(cleaned)
                || "收藏".equals(cleaned)
                || "常用".equals(cleaned)
                || "最近".equals(cleaned)
                || "未分组".equals(cleaned);
    }

    static String resolveNewGroup(String raw, List<String> existingGroups) {
        String cleaned = cleanGroup(raw);
        if (cleaned.isEmpty()
                || cleaned.length() > MAX_GROUP_LENGTH
                || isReservedGroup(cleaned)) {
            return null;
        }
        if (existingGroups != null) {
            for (String existing : existingGroups) {
                String candidate = cleanGroup(existing);
                if (!candidate.isEmpty() && candidate.equalsIgnoreCase(cleaned)) {
                    return candidate;
                }
            }
        }
        return cleaned;
    }

    static List<String> groups(List<ServerProfile> profiles) {
        List<String> result = new ArrayList<>();
        if (profiles == null) {
            return result;
        }
        for (ServerProfile profile : profiles) {
            if (profile == null) {
                continue;
            }
            String group = cleanGroup(profile.group);
            if (!group.isEmpty() && !result.contains(group)) {
                result.add(group);
            }
        }
        return result;
    }

    static boolean hasGroup(List<ServerProfile> profiles, String groupName) {
        String target = cleanGroup(groupName);
        if (target.isEmpty() || profiles == null) {
            return false;
        }
        for (ServerProfile profile : profiles) {
            if (profile != null && target.equals(cleanGroup(profile.group))) {
                return true;
            }
        }
        return false;
    }

    static boolean hasGrouped(List<ServerProfile> profiles) {
        if (profiles == null) {
            return false;
        }
        for (ServerProfile profile : profiles) {
            if (profile != null && !cleanGroup(profile.group).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    static boolean hasUngrouped(List<ServerProfile> profiles) {
        if (profiles == null) {
            return false;
        }
        for (ServerProfile profile : profiles) {
            if (profile != null && cleanGroup(profile.group).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    static boolean showsUngroupedFilter(List<ServerProfile> profiles) {
        return hasGrouped(profiles) && hasUngrouped(profiles);
    }

    static boolean isFilterAvailable(Filter filter, String groupName, List<ServerProfile> profiles) {
        if (filter == null) {
            return true;
        }
        switch (filter) {
            case GROUP:
                return hasGroup(profiles, groupName);
            case UNGROUPED:
                return showsUngroupedFilter(profiles);
            default:
                return true;
        }
    }

    static List<ServerProfile> filter(
            List<ServerProfile> profiles,
            String query,
            Filter filter,
            String groupName) {
        List<ServerProfile> result = new ArrayList<>();
        if (profiles == null) {
            return result;
        }
        String keyword = normalizeQuery(query);
        Filter active = filter == null ? Filter.ALL : filter;
        String targetGroup = cleanGroup(groupName);
        for (ServerProfile profile : profiles) {
            if (profile == null) {
                continue;
            }
            if (!matchesFilter(profile, active, targetGroup)) {
                continue;
            }
            if (!matches(profile, keyword)) {
                continue;
            }
            result.add(profile);
        }
        if (active == Filter.COMMON) {
            result.sort((left, right) -> {
                int count = Integer.compare(right.openCount, left.openCount);
                if (count != 0) {
                    return count;
                }
                return Long.compare(right.lastOpenedAt, left.lastOpenedAt);
            });
        } else if (active == Filter.RECENT) {
            result.sort((left, right) -> Long.compare(right.lastOpenedAt, left.lastOpenedAt));
        }
        return result;
    }

    private static boolean matchesFilter(ServerProfile profile, Filter filter, String groupName) {
        switch (filter) {
            case FAVORITES:
                return profile.favorite;
            case COMMON:
                return profile.openCount > 0;
            case RECENT:
                return profile.lastOpenedAt > 0;
            case GROUP:
                return !groupName.isEmpty() && groupName.equals(cleanGroup(profile.group));
            case UNGROUPED:
                return cleanGroup(profile.group).isEmpty();
            case ALL:
            default:
                return true;
        }
    }

    private static boolean matches(ServerProfile profile, String keyword) {
        if (keyword.isEmpty()) {
            return true;
        }
        if (contains(profile.name, keyword)) {
            return true;
        }
        if (contains(profile.url, keyword)) {
            return true;
        }
        return contains(cleanGroup(profile.group), keyword);
    }

    private static boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }

    static List<ServerProfile> favorites(List<ServerProfile> profiles) {
        List<ServerProfile> result = new ArrayList<>();
        if (profiles == null) {
            return result;
        }
        for (ServerProfile profile : profiles) {
            if (profile != null && profile.favorite) {
                result.add(profile);
            }
        }
        return result;
    }

    static List<ServerProfile> recentNonFavorites(List<ServerProfile> profiles, int limit) {
        List<ServerProfile> result = new ArrayList<>();
        if (profiles == null || limit <= 0) {
            return result;
        }
        for (ServerProfile profile : profiles) {
            if (profile != null && !profile.favorite && profile.lastOpenedAt > 0) {
                result.add(profile);
            }
        }
        result.sort((left, right) -> Long.compare(right.lastOpenedAt, left.lastOpenedAt));
        if (result.size() > limit) {
            return new ArrayList<>(result.subList(0, limit));
        }
        return result;
    }

    static List<ServerProfile> quickSearch(List<ServerProfile> profiles, String query) {
        List<ServerProfile> result = new ArrayList<>();
        String keyword = normalizeQuery(query);
        if (profiles == null || keyword.isEmpty()) {
            return result;
        }
        for (ServerProfile profile : profiles) {
            if (profile != null && profile.favorite && matches(profile, keyword)) {
                result.add(profile);
            }
        }
        for (ServerProfile profile : profiles) {
            if (profile != null && !profile.favorite && matches(profile, keyword)) {
                result.add(profile);
            }
        }
        return result;
    }

    static void markOpened(ServerProfile profile, long now) {
        if (profile == null) {
            return;
        }
        profile.lastOpenedAt = now;
        profile.openCount += 1;
    }
}
