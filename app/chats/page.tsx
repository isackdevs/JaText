import { Suspense } from "react";
import ChatApp from "@/components/ChatApp";

export default function ChatsPage() {
  return (
    <Suspense fallback={<div className="h-dvh" />}>
      <ChatApp />
    </Suspense>
  );
}
