package qx;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 本人课表及本人学期列表请求范围过滤：
 * 只放行当前已登录账号的本人课表（getKb & kbdetail_bz/kbdetail_bz_1，且 bjdm/jsdm 为空）
 * 及当前账号学期列表（getKb/getXtgn & xnxq）走静默 SWR 路径。
 */
public final class OwnTimetableRequest {
    private static final Set<String> ARGUMENTS = new HashSet<>(Arrays.asList(
            "action", "step", "usertype", "userid", "userId", "uuid", "xxdm", "xnxq",
            "bjdm", "jsdm", "week", "data", "kblx", "channel", "zc"));

    private OwnTimetableRequest() {
    }

    public static boolean matches(Map<String, String> input, String school, String user, String role) {
        if (input == null || empty(school) || empty(user) || empty(role) || !ARGUMENTS.containsAll(input.keySet())) {
            return false;
        }
        for (Object value : input.values()) {
            if (value != null && !(value instanceof String)) return false;
        }
        String action = input.get("action");
        String step = input.get("step");
        boolean ownSchedule = "getKb".equals(action) && ("kbdetail_bz".equals(step) || "kbdetail_bz_1".equals(step));
        boolean semesters = "xnxq".equals(step) && ("getKb".equals(action) || "getXtgn".equals(action));
        if ((!ownSchedule && !semesters) || !role.equals(input.get("usertype"))) return false;
        if (!empty(input.get("bjdm")) || !empty(input.get("jsdm"))) return false;
        if (!empty(input.get("xxdm")) && !input.get("xxdm").equals(school)) return false;
        if (!empty(input.get("uuid")) && !input.get("uuid").equals(user)) return false;
        String explicit = input.get("userId");
        String local = input.get("userid");
        String shortUser = user.substring(user.indexOf('_') + 1);
        return (!empty(explicit) || !empty(local))
                && (empty(explicit) || user.equals(explicit) || shortUser.equals(explicit))
                && (empty(local) || user.equals(local) || shortUser.equals(local));
    }

    private static boolean empty(String value) {
        return value == null || value.isEmpty();
    }
}
