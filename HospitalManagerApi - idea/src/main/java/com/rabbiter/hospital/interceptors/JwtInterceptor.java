package com.rabbiter.hospital.interceptors;

import com.auth0.jwt.exceptions.TokenExpiredException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbiter.hospital.mapper.OrderMapper;
import com.rabbiter.hospital.pojo.Orders;
import com.rabbiter.hospital.utils.JwtUtil;
import com.rabbiter.hospital.utils.ResponseData;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 登录验证和角色权限：除公开接口外都要带token；管理员可访问全部接口，
 * 医生和患者只能访问各自清单里的接口，且只能操作自己的数据。
 * 新增接口默认只有管理员能访问，需要开放时加到对应清单。
 */
@Component
public class JwtInterceptor implements HandlerInterceptor {
    public static final String ADMIN = "admin";
    public static final String DOCTOR = "doctor";
    public static final String PATIENT = "patient";
    /** 请求属性：当前登录角色和账号，供controller使用 */
    public static final String LOGIN_ROLE = "loginRole";
    public static final String LOGIN_ID = "loginId";

    /** 不需要登录的接口 */
    private static final Set<String> PUBLIC_PATHS = setOf(
            "/admin/login", "/doctor/login", "/patient/login", "/patient/loginwx",
            "/patient/addPatient", "/error");

    /** 医生可访问的接口 */
    private static final Set<String> DOCTOR_PATHS = setOf(
            "/admin/findDoctor",
            "/doctor/findOrderByNull", "/doctor/findPatientById",
            "/order/findOrderByDid", "/order/findOrderFinish", "/order/orderPeopleByDid",
            "/order/updateOrder", "/order/updateOrderByAdd", "/order/findTotalPrice",
            "/order/orderSeven", "/order/orderSection",
            "/drug/findAllDrugs", "/drug/findDrug", "/drug/reduceDrugNumber",
            "/check/findAllChecks", "/check/findCheck",
            "/bed/findNullBed", "/bed/updateBed", "/bed/sendMessage", "/bed/getStatusByPid/{pid}");

    /** 患者可访问的接口 */
    private static final Set<String> PATIENT_PATHS = setOf(
            "/admin/findDoctor",
            "/doctor/findPatientById", "/doctor/updateStar",
            "/patient/findDoctorBySection", "/patient/addOrder", "/patient/findOrderByPid", "/patient/pdf",
            "/arrange/findByTime", "/order/findOrderTime", "/order/updatePrice",
            "/bed/findBedByPid");

    /** 这个接口里的dId是要查看的医生，不要求是本人 */
    private static final String FIND_DOCTOR = "/admin/findDoctor";

    @Resource
    private OrderMapper orderMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        //跨域预检和图片等静态资源不是controller方法，直接放行
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        String path = matchedPath(request);
        if (PUBLIC_PATHS.contains(path)) {
            return true;
        }

        DecodedJWT jwt;
        try {
            jwt = JwtUtil.verify(request.getHeader("token"));
        } catch (TokenExpiredException e) {
            return reject(response, 401, "登录已过期，请重新登录");
        } catch (Exception e) {
            return reject(response, 401, "请先登录");
        }

        String role;
        String id;
        if ((id = jwt.getClaim("aId").asString()) != null) {
            role = ADMIN;
        } else if ((id = jwt.getClaim("dId").asString()) != null) {
            role = DOCTOR;
        } else if ((id = jwt.getClaim("pId").asString()) != null) {
            role = PATIENT;
        } else {
            return reject(response, 401, "请先登录");
        }
        request.setAttribute(LOGIN_ROLE, role);
        request.setAttribute(LOGIN_ID, Integer.valueOf(id));

        if (ADMIN.equals(role)) {
            return true;
        }
        Set<String> allowed = DOCTOR.equals(role) ? DOCTOR_PATHS : PATIENT_PATHS;
        if (!allowed.contains(path) || !isOwnData(request, path, role, id)) {
            return reject(response, 403, "没有权限访问");
        }
        return true;
    }

    /** 医生的dId、患者的pId必须是本人，挂号单oId必须属于本人 */
    private boolean isOwnData(HttpServletRequest request, String path, String role, String id) {
        boolean doctor = DOCTOR.equals(role);
        if (!(doctor && FIND_DOCTOR.equals(path)) && !allEquals(request.getParameterValues(doctor ? "dId" : "pId"), id)) {
            return false;
        }
        String[] oIds = request.getParameterValues("oId");
        if (oIds == null || "/patient/addOrder".equals(path)) {
            return true;
        }
        for (String oId : oIds) {
            Orders order;
            try {
                order = this.orderMapper.selectById(Integer.valueOf(oId.trim()));
            } catch (NumberFormatException e) {
                return false;
            }
            if (order == null || !id.equals(String.valueOf(doctor ? order.getdId() : order.getPId()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean allEquals(String[] values, String expected) {
        return values == null || Arrays.stream(values).allMatch(v -> expected.equals(v.trim()));
    }

    /** 用Spring实际匹配到的接口路径判断，避免用原始地址时被特殊写法绕过 */
    private static String matchedPath(HttpServletRequest request) {
        String path = String.valueOf(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    private static boolean reject(HttpServletResponse response, int status, String msg) throws Exception {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().print(new ObjectMapper().writeValueAsString(new ResponseData(status, msg, null)));
        return false;
    }

    private static Set<String> setOf(String... paths) {
        return new HashSet<>(Arrays.asList(paths));
    }
}
