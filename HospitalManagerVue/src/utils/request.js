import axios from "axios"
import { Message } from "element-ui";
import { getToken, clearToken } from "@/utils/storage.js";

//全局定义一个单例的axios对象
const request = axios.create({
  baseURL: "http://localhost:9000",
  timeout: 8000
});
//全局拦截器，所有请求都会先执行这个
request.interceptors.request.use(config => {
  // Do something before request is sent
  const token = getToken();
  if (token !== null) {
    //在请求的头部加入token
    config.headers["token"] = token;
  }
  return config;
}, error => {
  // Do something with request error
  return Promise.reject(error);
});
//未登录或登录过期时回到登录页，没有权限时给出提示
request.interceptors.response.use(response => response, error => {
  const status = error.response && error.response.status;
  if (status === 401) {
    //同时有多个请求失败时只提示一次
    if (getToken() !== null) {
      clearToken();
      Message.error("登录已过期，请重新登录");
    }
    window.location.hash = "#/login";
  } else if (status === 403) {
    Message.error("没有权限访问");
  }
  return Promise.reject(error);
});
// 导出axios对象
export default request;