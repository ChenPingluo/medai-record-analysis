package com.medai.common.context;

/**
 * 用户上下文工具类：基于 ThreadLocal 存取当前登录用户。
 *
 * <p>业务代码统一通过本类获取当前登录人信息，禁止私自解析请求 Header。</p>
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> CONTEXT_HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    /**
     * 设置当前线程的登录用户。
     *
     * @param user 登录用户对象
     */
    public static void set(LoginUser user) {
        CONTEXT_HOLDER.set(user);
    }

    /**
     * {@link #set(LoginUser)} 的别名方法。
     *
     * @param user 登录用户对象
     */
    public static void setLoginUser(LoginUser user) {
        CONTEXT_HOLDER.set(user);
    }

    /**
     * 获取当前登录用户完整对象（未登录返回 null）。
     */
    public static LoginUser get() {
        return CONTEXT_HOLDER.get();
    }

    /**
     * {@link #get()} 的别名方法。
     */
    public static LoginUser getLoginUser() {
        return CONTEXT_HOLDER.get();
    }

    /** 获取当前登录用户 ID（未登录返回 null）。 */
    public static Long getUserId() {
        LoginUser user = CONTEXT_HOLDER.get();
        return user == null ? null : user.getUserId();
    }

    /** 获取当前登录账号（未登录返回 null）。 */
    public static String getUsername() {
        LoginUser user = CONTEXT_HOLDER.get();
        return user == null ? null : user.getUsername();
    }

    /** 获取当前登录角色（未登录返回 null）。 */
    public static String getRole() {
        LoginUser user = CONTEXT_HOLDER.get();
        return user == null ? null : user.getRole();
    }

    /** 获取当前登录用户真实姓名（未登录返回 null）。 */
    public static String getRealName() {
        LoginUser user = CONTEXT_HOLDER.get();
        return user == null ? null : user.getRealName();
    }

    /** 获取当前登录用户科室（未登录返回 null）。 */
    public static String getDepartment() {
        LoginUser user = CONTEXT_HOLDER.get();
        return user == null ? null : user.getDepartment();
    }

    /** 判断当前登录用户是否为管理员（角色为 ADMIN）。 */
    public static boolean isAdmin() {
        return "ADMIN".equals(getRole());
    }

    /** 清理当前线程的用户上下文（必须在请求结束时调用，防止内存泄漏）。 */
    public static void clear() {
        CONTEXT_HOLDER.remove();
    }
}
