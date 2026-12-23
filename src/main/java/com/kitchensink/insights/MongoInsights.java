package com.kitchensink.insights;

import java.util.ArrayList;
import java.util.List;

import com.kitchensink.member.Member;
import org.bson.Document;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.stereotype.Service;

/**
 * Reads how MongoDB really stores and queries members, for the "Behind the scenes" demo page.
 * Read-only, and only in the "local" profile: a real deployment should not show database internals.
 */
@Service
@Profile("local")
public class MongoInsights {

    private static final JsonWriterSettings SHELL_STYLE =
            JsonWriterSettings.builder().outputMode(JsonMode.SHELL).indent(true).build();

    private final MongoOperations mongo;

    public MongoInsights(MongoOperations mongo) {
        this.mongo = mongo;
    }

    /** The latest member (an ObjectId starts with its creation time) exactly as stored, or null when there are none. */
    public StoredMember newestMember() {
        Document stored = mongo.getCollection(Member.COLLECTION).find().sort(new Document("_id", -1)).first();
        return stored == null ? null : new StoredMember(mongo.getConverter().read(Member.class, stored), json(stored));
    }

    public List<IndexDetails> indexes() {
        List<IndexDetails> indexes = new ArrayList<>();
        for (Document index : mongo.getCollection(Member.COLLECTION).listIndexes()) {
            indexes.add(new IndexDetails(index.getString("name"), index.get("key", Document.class).toJson(),
                    index.getBoolean("unique", false)));
        }
        return indexes;
    }

    public String validationRules() {
        Document options = mongo.execute(db -> db.listCollections()
                .filter(new Document("name", Member.COLLECTION)).first()).get("options", Document.class);
        return json(options.get("validator", Document.class));
    }

    /** Explains the query behind the first page of the member list, sorted by name and then id. */
    public QueryPlan memberListPlan(int pageSize) {
        Document explained = mongo.executeCommand(new Document("explain",
                new Document("find", Member.COLLECTION).append("sort", new Document("name", 1).append("_id", 1))
                        .append("limit", pageSize))
                .append("verbosity", "executionStats"));

        Document plan = explained.get("queryPlanner", Document.class).get("winningPlan", Document.class);
        // Depending on the engine MongoDB picks, the stages may be one level further down.
        plan = plan.get("queryPlan", plan);
        List<String> stages = new ArrayList<>();
        String index = null;
        for (Document stage = plan; stage != null; stage = stage.get("inputStage", Document.class)) {
            stages.addFirst(stage.getString("stage"));
            if (stage.containsKey("indexName")) {
                index = stage.getString("indexName");
            }
        }

        Document stats = explained.get("executionStats", Document.class);
        return new QueryPlan(stages, index, number(stats, "totalKeysExamined"), number(stats, "totalDocsExamined"),
                number(stats, "nReturned"));
    }

    private static long number(Document document, String field) {
        return document.get(field, Number.class).longValue();
    }

    private static String json(Document document) {
        return document.toJson(SHELL_STYLE);
    }

    public record StoredMember(Member member, String json) {
    }

    public record IndexDetails(String name, String key, boolean unique) {
    }

    /** Stages are in the order MongoDB runs them. */
    public record QueryPlan(List<String> stages, String index, long keysExamined, long documentsExamined,
            long returned) {

        public boolean sortsInMemory() {
            return stages.contains("SORT");
        }
    }
}
