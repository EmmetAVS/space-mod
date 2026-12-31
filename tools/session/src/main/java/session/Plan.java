package session;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** The steps as they are played: blind groups in an order chosen by lot, the same for every program of a run. */
public final class Plan {
    static List<Step> steps(Session session) {
        List<Step> steps = new ArrayList<>(session.steps());
        Set<Step.Group> done = new HashSet<>();
        for (int i = 0; i < steps.size(); i++) {
            Step.Group group = steps.get(i).group;
            if (group == null || !done.add(group)) {
                continue;
            }
            List<Integer> places = new ArrayList<>();
            List<Step> members = new ArrayList<>();
            for (int k = 0; k < steps.size(); k++) {
                if (steps.get(k).group == group) {
                    places.add(k);
                    members.add(steps.get(k));
                }
            }
            if (group.blind) {
                Collections.shuffle(members, new Random(Long.getLong("session.seed", 0) + i));
            }
            for (int k = 0; k < members.size(); k++) {
                members.get(k).place = k + 1;
                steps.set(places.get(k), members.get(k));
            }
        }
        return steps;
    }

    static List<Map<String, Object>> describe(List<Step> steps) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Step step : steps) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("number", out.size() + 1);
            one.put("title", step.title);
            one.put("seconds", step.seconds);
            one.put("continues", step.continues());
            one.put("watch", step.watch);
            out.add(one);
        }
        return out;
    }

    /** Lists the steps in a plain Java, without the game: {@code java session.Plan <class>}. */
    public static void main(String[] arguments) throws ReflectiveOperationException {
        Session session = (Session) Class.forName(arguments[0]).getConstructor().newInstance();
        System.out.println("STEPS " + new com.google.gson.Gson().toJson(describe(steps(session))));
    }

    private Plan() {}
}
