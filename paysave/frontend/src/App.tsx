import { Navigate, Route, Routes } from "react-router-dom";
import Layout from "./components/Layout";
import { useAuth } from "./context/AuthContext";
import ExceptionsPage from "./pages/ExceptionsPage";
import FailuresPage from "./pages/FailuresPage";
import LoginPage from "./pages/LoginPage";
import OverviewPage from "./pages/OverviewPage";
import PaymentTimelinePage from "./pages/PaymentTimelinePage";
import ReviewQueuePage from "./pages/ReviewQueuePage";

function ProtectedLayout() {
  const { isAuthenticated } = useAuth();
  if (!isAuthenticated) return <Navigate to="/login" replace />;
  return <Layout />;
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<ProtectedLayout />}>
        <Route path="/" element={<OverviewPage />} />
        <Route path="/failures" element={<FailuresPage />} />
        <Route path="/exceptions" element={<ExceptionsPage />} />
        <Route path="/review-queue" element={<ReviewQueuePage />} />
        <Route path="/payments/:paymentId" element={<PaymentTimelinePage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
