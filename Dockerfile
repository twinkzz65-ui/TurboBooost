FROM node:20-alpine
WORKDIR /app

# Install server deps
COPY server/package.json server/package-lock.json* ./server/
RUN cd server && npm install --omit=dev

# Copy app
COPY server ./server
COPY web ./web
COPY assets ./assets
COPY bot ./bot

# Optional: run bot in same process later; for now API serves web
ENV NODE_ENV=production
WORKDIR /app/server
EXPOSE 3000
CMD ["npm", "start"]
