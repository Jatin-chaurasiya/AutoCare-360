import axios from "axios";
import API_ENDPOINTS from "./apiEndpoints";

const api = axios.create({
  baseURL: API_ENDPOINTS.BASE_URL,
  timeout: 15000,
  headers: {
    "Content-Type": "application/json",
  },
});

api.interceptors.request.use(
  (config) => {
    const token = sessionStorage.getItem("token");

    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }

    return config;
  },

  (error) => Promise.reject(error)
);

const getReadableErrorMessage = (error) => {
  if (!error) return "An unexpected error occurred.";

  if (!error.response) {
    if (error.code === "ECONNABORTED") {
      return "Request timed out. Please try again.";
    }
    if (error.request) {
      return "Network error: Unable to reach the server. Please check your connection.";
    }
    return error.message || "Unable to send request.";
  }

  const { status, data } = error.response;
  const backendMessage =
    typeof data === "string" ? data : data?.message || data?.error;

  switch (status) {
    case 400:
      return backendMessage || "Invalid request. Please check your input.";
    case 401:
      return "Your session has expired. Please log in again.";
    case 403:
      return backendMessage || "You do not have permission to perform this action.";
    case 404:
      return backendMessage || "The requested resource was not found.";
    case 409:
<<<<<<< ours
=======
      if (
        backendMessage &&
        backendMessage.toLowerCase().includes("slot")
      ) {
        return "Sorry, this appointment slot has just been booked by another customer. Please select another available slot.";
      }
>>>>>>> theirs
      return (
        backendMessage ||
        "This record was updated by another request. Please refresh and try again."
      );
    case 500:
      return "Server error occurred. Please try again shortly.";
    default:
      return backendMessage || `Request failed (${status}).`;
  }
};

api.interceptors.response.use(
  (response) => response,

  (error) => {
    const userMessage = getReadableErrorMessage(error);
    error.userMessage = userMessage;

    if (error.response) {
      console.error(
        "API Error:",
        error.response.status,
        error.response.data
      );

      if (error.response.status === 401) {
        sessionStorage.removeItem("token");
        sessionStorage.removeItem("instant_mechanic_auth");
        window.dispatchEvent(new Event("autocare:unauthorized"));
      }
    } else if (error.request) {
      console.error("Network Error: Server not reachable");
    } else {
      console.error("Request Error:", error.message);
    }

    return Promise.reject(error);
  }
);

export default api;