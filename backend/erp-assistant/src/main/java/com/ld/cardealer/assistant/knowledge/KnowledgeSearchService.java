package com.ld.cardealer.assistant.knowledge;

import com.ld.cardealer.assistant.knowledge.KnowledgeBundleLoader.KnowledgeBundle;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class KnowledgeSearchService {

    private static final double K1 = 1.5;
    private static final double B = 0.75;
    private static final Set<String> STOP_WORDS = Set.of(
            "怎么", "如何", "什么", "为什么", "请问", "可以", "需要", "系统", "怎么在", "一个", "这个", "那个",
            "哪些", "哪里", "多少", "是否", "以及", "的话", "时候", "应该", "我们", "他们", "帮助", "助手"
    );

    private final KnowledgeBundleLoader loader;
    private final List<TokenizedChunk> index;
    private final double avgLength;

    public KnowledgeSearchService(KnowledgeBundleLoader loader) {
        this.loader = loader;
        KnowledgeBundle bundle = loader.bundle();
        List<TokenizedChunk> built = new ArrayList<>();
        long totalLength = 0;
        int index = 0;
        for (KnowledgeModels.Chunk chunk : bundle.chunks()) {
            List<String> tokens = tokenize(chunk.sectionTitle() + " " + chunk.content());
            built.add(new TokenizedChunk(chunk, tokens, index++));
            totalLength += tokens.size();
        }
        this.index = List.copyOf(built);
        this.avgLength = index == 0 ? 1.0 : Math.max(1.0, (double) totalLength / index);
    }

    public KnowledgeBundle bundle() {
        return loader.bundle();
    }

    public List<KnowledgeModels.Chunk> allChunks() {
        return index.stream().map(TokenizedChunk::chunk).toList();
    }

    public KnowledgeModels.Chunk findSection(String docId, String sectionId) {
        if (docId == null || sectionId == null) {
            return null;
        }
        String normalizedDoc = docId.trim();
        String normalizedSection = sectionId.trim();
        if (normalizedSection.startsWith("section-")) {
            normalizedSection = normalizedSection;
        } else if (!normalizedSection.startsWith("#")) {
            normalizedSection = "section-" + normalizedSection;
        }
        for (KnowledgeModels.Chunk chunk : allChunks()) {
            if (chunk.docId().equals(normalizedDoc) && chunk.sectionId().equals(normalizedSection)) {
                return chunk;
            }
        }
        for (KnowledgeModels.Chunk chunk : allChunks()) {
            if (chunk.docId().equals(normalizedDoc) && chunk.sectionId().equals("section-" + normalizedSection)) {
                return chunk;
            }
        }
        return null;
    }

    public List<KnowledgeModels.Chunk> chunksForModule(String module) {
        if (module == null || module.isBlank()) {
            return allChunks();
        }
        String normalized = module.trim().toLowerCase(Locale.ROOT);
        return index.stream()
                .map(TokenizedChunk::chunk)
                .filter(chunk -> normalized.equals(chunk.module())
                        || normalized.equals(chunk.docId())
                        || (chunk.docId() != null && chunk.docId().contains(normalized)))
                .toList();
    }

    public KnowledgeModels.SearchResult search(String query, String module, int limit, List<String> preferredModules) {
        String normalizedQuery = query == null ? "" : query.trim();
        if (normalizedQuery.isEmpty()) {
            return new KnowledgeModels.SearchResult(List.of(), "EMPTY");
        }
        List<String> queryTokens = tokenize(normalizedQuery);
        if (queryTokens.isEmpty()) {
            return new KnowledgeModels.SearchResult(List.of(), "NO_TOKENS");
        }
        Map<String, Integer> queryFrequency = new HashMap<>();
        for (String token : queryTokens) {
            queryFrequency.merge(token, 1, Integer::sum);
        }
        String normalizedModule = module == null || module.isBlank() ? null : module.trim();
        List<KnowledgeModels.SearchHit> hits = new ArrayList<>();
        int n = Math.max(1, index.size());
        for (TokenizedChunk item : index) {
            KnowledgeModels.Chunk chunk = item.chunk();
            if (!matchesModule(chunk, normalizedModule, preferredModules)) {
                continue;
            }
            double score = bm25(item, queryFrequency, n);
            if (score <= 0.0) {
                continue;
            }
            if (chunk.priority() >= 3) {
                score *= 1.65;
            } else if (chunk.priority() == 2) {
                score *= 1.0;
            }
            if (normalizedModule != null && moduleMatches(chunk, normalizedModule)) {
                score *= 1.25;
            }
            if (chunk.content().contains(normalizedQuery)) {
                score += 4.0;
            }
            hits.add(new KnowledgeModels.SearchHit(chunk, round(score)));
        }
        hits.sort(Comparator
                .comparingDouble(KnowledgeModels.SearchHit::score).reversed()
                .thenComparing(hit -> hit.chunk().priority(), Comparator.reverseOrder())
                .thenComparing(hit -> hit.chunk().id()));
        List<KnowledgeModels.SearchHit> limited = hits.size() <= limit ? hits : hits.subList(0, limit);
        return new KnowledgeModels.SearchResult(List.copyOf(limited), "BM25");
    }

    public List<KnowledgeModels.SearchHit> searchTop(String query, String module, int limit) {
        return search(query, module, limit, List.of()).hits();
    }

    public KnowledgeModels.SearchHit bestGuardMatch(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String normalized = query.toLowerCase(Locale.ROOT);
        double best = 0.0;
        KnowledgeModels.Chunk bestChunk = null;
        for (KnowledgeModels.GuardRule rule : bundle().guards()) {
            int matched = 0;
            int longestTrigger = 0;
            for (String trigger : rule.triggers()) {
                if (trigger != null && normalized.contains(trigger.toLowerCase(Locale.ROOT))) {
                    matched += 1;
                    longestTrigger = Math.max(longestTrigger, trigger.length());
                }
            }
            if (matched == 0) {
                continue;
            }
            if (matched == 1 && longestTrigger < 3) {
                continue;
            }
            double score = matched * 2.0;
            if (score > best) {
                best = score;
                bestChunk = new KnowledgeModels.Chunk(
                        "guard:" + rule.id(),
                        "guard-" + rule.module(),
                        "常见拦截排查",
                        "guard-" + rule.id(),
                        rule.answer(),
                        rule.module(),
                        "guard",
                        3,
                        rule.answer(),
                        rule.triggers()
                );
            }
        }
        if (bestChunk == null) {
            return null;
        }
        return new KnowledgeModels.SearchHit(bestChunk, best);
    }

    public KnowledgeModels.UnsupportedItem matchUnsupported(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String normalized = query.toLowerCase(Locale.ROOT);
        KnowledgeModels.UnsupportedItem best = null;
        int bestScore = 0;
        for (KnowledgeModels.UnsupportedItem item : bundle().unsupported()) {
            int score = 0;
            for (String trigger : item.triggers()) {
                if (trigger != null && normalized.contains(trigger.toLowerCase(Locale.ROOT))) {
                    score += trigger.length() >= 2 ? 1 : 0;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = item;
            }
        }
        return bestScore > 0 ? best : null;
    }

    public List<KnowledgeModels.GlossaryTerm> lookupGlossary(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String normalized = keyword.trim().toLowerCase(Locale.ROOT);
        return bundle().glossary().stream()
                .filter(term -> term.term().toLowerCase(Locale.ROOT).contains(normalized)
                        || normalized.contains(term.term().toLowerCase(Locale.ROOT))
                        || term.english().toLowerCase(Locale.ROOT).contains(normalized)
                        || term.description().toLowerCase(Locale.ROOT).contains(normalized))
                .sorted(Comparator.comparing(KnowledgeModels.GlossaryTerm::term))
                .toList();
    }

    public List<KnowledgeModels.Route> permittedRoutes(TenantContext.CurrentUser user) {
        if (user == null) {
            return List.of();
        }
        List<KnowledgeModels.Route> permitted = new ArrayList<>();
        for (KnowledgeModels.Route route : bundle().routes()) {
            if (route.roles() == null || route.roles().isEmpty() || user.hasAllTenantScope()) {
                permitted.add(route);
                continue;
            }
            boolean allowed = route.roles().stream().anyMatch(user::hasRole);
            if (allowed) {
                permitted.add(route);
            }
        }
        permitted.sort(Comparator.comparing(KnowledgeModels.Route::path));
        return List.copyOf(permitted);
    }

    public List<KnowledgeModels.Route> lookupPermittedRoutes(TenantContext.CurrentUser user, String keyword,
                                                             int limit) {
        List<KnowledgeModels.Route> permitted = permittedRoutes(user);
        if (keyword == null || keyword.isBlank()) {
            return permitted.stream().limit(limit).toList();
        }
        String normalized = keyword.trim().toLowerCase(Locale.ROOT);
        List<KnowledgeModels.Route> scored = permitted.stream()
                .filter(route -> route.title().toLowerCase(Locale.ROOT).contains(normalized)
                        || route.path().toLowerCase(Locale.ROOT).contains(normalized)
                        || normalized.contains(route.title().toLowerCase(Locale.ROOT))
                        || route.module().toLowerCase(Locale.ROOT).contains(normalized))
                .toList();
        if (!scored.isEmpty()) {
            return scored.stream().limit(limit).toList();
        }
        List<KnowledgeModels.Route> expanded = new ArrayList<>();
        for (KnowledgeModels.Route route : permitted) {
            if (routeMatchesKeyword(route, normalized)) {
                expanded.add(route);
            }
        }
        return expanded.stream().limit(limit).toList();
    }

    public List<KnowledgeModels.Route> routesForPaths(List<String> paths, TenantContext.CurrentUser user) {
        if (paths == null || paths.isEmpty()) {
            return List.of();
        }
        List<KnowledgeModels.Route> permitted = permittedRoutes(user);
        List<KnowledgeModels.Route> result = new ArrayList<>();
        for (String path : paths) {
            permitted.stream()
                    .filter(route -> route.path().equals(path))
                    .findFirst()
                    .ifPresent(result::add);
        }
        return List.copyOf(result);
    }

    public List<String> suggestedQuestions(TenantContext.CurrentUser user, String currentPath) {
        String path = currentPath == null ? "" : currentPath.trim();
        List<String> questions = new ArrayList<>();
        if (path.startsWith("/sales-orders") || path.startsWith("/delivery")) {
            questions.addAll(List.of(
                    "新车订单满足什么条件才能交车？",
                    "交车时提示 PDI 未通过怎么处理？",
                    "怎么申请特批放车？"
            ));
        } else if (path.startsWith("/vehicles") || path.startsWith("/purchases") || path.startsWith("/vehicle/")) {
            questions.addAll(List.of(
                    "整车采购入库怎么操作？",
                    "车辆质损隔离后怎么处理？",
                    "怎么发起跨店调拨？"
            ));
        } else if (path.startsWith("/finance")) {
            questions.addAll(List.of(
                    "日终对账差异怎么处理？",
                    "月度关账前需要检查什么？",
                    "反关账怎么发起和审批？"
            ));
        } else if (path.startsWith("/aftersales")) {
            questions.addAll(List.of(
                    "售后工单派工前要签什么？",
                    "配件 FIFO 领料怎么操作？",
                    "售后反结算怎么走？"
            ));
        } else if (path.startsWith("/iam") || path.startsWith("/system")) {
            questions.addAll(List.of(
                    "怎么给员工分配角色？",
                    "门店切换后数据范围怎么生效？",
                    "怎么给门店开通品牌授权？"
            ));
        } else if (path.startsWith("/hr")) {
            questions.addAll(List.of(
                    "考勤月度锁定后怎么解锁？",
                    "绩效考核单怎么提交审批？",
                    "系统支持给员工算工资和个税吗？"
            ));
        } else if (path.startsWith("/crm")) {
            questions.addAll(List.of(
                    "怎么新建 CRM 线索？",
                    "关怀任务怎么完成？",
                    "预约到店后怎么接车？"
            ));
        } else {
            questions.addAll(List.of(
                    "新车订单满足什么条件才能交车？",
                    "怎么发起跨店调拨？",
                    "日终对账差异怎么处理？",
                    "系统支持给员工算工资和个税吗？"
            ));
        }
        for (String extra : List.of(
                "怎么发起特批放车？",
                "配件 FIFO 领料怎么操作？",
                "月度关账前需要检查什么？"
        )) {
            if (questions.size() < 5 && !questions.contains(extra)) {
                questions.add(extra);
            }
        }
        return questions.stream().limit(5).toList();
    }

    private boolean matchesModule(KnowledgeModels.Chunk chunk, String module, List<String> preferredModules) {
        if (module == null || module.isBlank()) {
            if (preferredModules == null || preferredModules.isEmpty()) {
                return true;
            }
            return true;
        }
        if (moduleMatches(chunk, module)) {
            return true;
        }
        if (preferredModules == null) {
            return false;
        }
        return preferredModules.stream().anyMatch(candidate -> moduleMatches(chunk, candidate));
    }

    private boolean moduleMatches(KnowledgeModels.Chunk chunk, String module) {
        String normalized = module.toLowerCase(Locale.ROOT);
        if (normalized.equals(chunk.module())) {
            return true;
        }
        if (chunk.docId() != null && chunk.docId().toLowerCase(Locale.ROOT).contains(normalized)) {
            return true;
        }
        return switch (normalized) {
            case "sales", "sales-orders" -> chunk.module().equals("sales");
            case "vehicle", "vehicles", "purchases" -> chunk.module().equals("vehicle");
            case "finance" -> chunk.module().equals("finance");
            case "aftersales" -> chunk.module().equals("aftersales");
            case "iam" -> chunk.module().equals("iam");
            case "hr" -> chunk.module().equals("hr");
            case "approval", "approvals" -> chunk.module().equals("approval");
            case "master", "crm", "analytics", "audit", "platform", "assistant", "dashboard" ->
                    chunk.module().equals(normalized);
            default -> false;
        };
    }

    private boolean routeMatchesKeyword(KnowledgeModels.Route route, String keyword) {
        String haystack = (route.title() + " " + route.path() + " " + route.module()).toLowerCase(Locale.ROOT);
        if (haystack.contains(keyword)) {
            return true;
        }
        for (int i = 0; i < keyword.length() - 1; i += 1) {
            String pair = keyword.substring(i, i + 2);
            if (pair.length() == 2 && haystack.contains(pair)) {
                return true;
            }
        }
        return false;
    }

    private double bm25(TokenizedChunk item, Map<String, Integer> queryFrequency, int documentCount) {
        double score = 0.0;
        double docLength = Math.max(1, item.tokens().size());
        Map<String, Integer> frequencies = item.frequencies();
        for (Map.Entry<String, Integer> entry : queryFrequency.entrySet()) {
            String token = entry.getKey();
            int tf = frequencies.getOrDefault(token, 0);
            if (tf == 0) {
                continue;
            }
            int df = documentFrequency(token);
            double idf = Math.log(1.0 + (documentCount - df + 0.5) / (df + 0.5));
            double numerator = tf * (K1 + 1.0);
            double denominator = tf + K1 * (1.0 - B + B * docLength / avgLength);
            double tokenScore = idf * numerator / denominator;
            if (token.length() == 2 && isChineseToken(token)) {
                tokenScore *= 1.2;
            }
            if (token.length() >= 3) {
                tokenScore *= 1.5;
            }
            score += tokenScore * (1.0 + Math.min(2, entry.getValue() - 1) * 0.3);
        }
        return score;
    }

    private int documentFrequency(String token) {
        int df = 0;
        for (TokenizedChunk item : index) {
            if (item.frequencies().containsKey(token)) {
                df += 1;
            }
        }
        return df;
    }

    private boolean isChineseToken(String token) {
        return token.chars().anyMatch(ch -> Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN);
    }

    public static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        List<String> tokens = new ArrayList<>();
        StringBuilder ascii = new StringBuilder();
        StringBuilder han = new StringBuilder();
        for (int i = 0; i < normalized.length(); i += 1) {
            char ch = normalized.charAt(i);
            boolean isHan = Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN;
            if (isHan) {
                flushAscii(ascii, tokens);
                han.append(ch);
                continue;
            }
            if (Character.isLetterOrDigit(ch)) {
                flushHan(han, tokens);
                ascii.append(ch);
                continue;
            }
            flushAscii(ascii, tokens);
            flushHan(han, tokens);
        }
        flushAscii(ascii, tokens);
        flushHan(han, tokens);
        Set<String> dedup = new LinkedHashSet<>(tokens);
        return new ArrayList<>(dedup);
    }

    private static void flushAscii(StringBuilder builder, List<String> tokens) {
        if (builder.isEmpty()) {
            return;
        }
        String token = builder.toString();
        builder.setLength(0);
        if (token.length() >= 2 && !STOP_WORDS.contains(token)) {
            tokens.add(token);
        }
    }

    private static void flushHan(StringBuilder builder, List<String> tokens) {
        if (builder.isEmpty()) {
            return;
        }
        String run = builder.toString();
        builder.setLength(0);
        if (run.length() == 1) {
            return;
        }
        for (int i = 0; i < run.length() - 1; i += 1) {
            String bigram = run.substring(i, i + 2);
            if (!STOP_WORDS.contains(bigram)) {
                tokens.add(bigram);
            }
        }
        if (run.length() <= 4 && !STOP_WORDS.contains(run)) {
            tokens.add(run);
        }
        for (String word : List.of("交车", "调拨", "关账", "特批", "采购", "入库", "质损", "工单",
                "配件", "领料", "盘点", "审批", "对账", "退款", "角色", "门店", "权限", "绩效",
                "考勤", "工资", "个税", "薪酬", "反结算", "合规", "毛利", "凭证")) {
            if (run.contains(word)) {
                tokens.add(word);
            }
        }
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    public static String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private record TokenizedChunk(
            KnowledgeModels.Chunk chunk,
            List<String> tokens,
            int index
    ) {
        Map<String, Integer> frequencies() {
            Map<String, Integer> frequencies = new HashMap<>();
            for (String token : tokens) {
                frequencies.merge(token, 1, Integer::sum);
            }
            return frequencies;
        }
    }
}
